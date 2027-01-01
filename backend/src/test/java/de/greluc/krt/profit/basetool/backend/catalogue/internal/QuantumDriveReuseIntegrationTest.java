/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.measured;
import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.preparedBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoices;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipTypeChoice;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.function.ThrowingSupplier;

/** Reuse and transactional visibility of public drive data (REQ-TRADE-017). */
@SpringBootTest
class QuantumDriveReuseIntegrationTest {

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @Autowired private QuantumDriveCatalogue catalogue;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private ShipTypeLoadoutPortRepository ports;
  @Autowired private ShipChoices choices;
  @Autowired private CacheManager caches;
  @Autowired private MasterDataCacheEvictionService evictions;

  @Test
  void repeatVisitsAcrossMembersReadOnlyOneRevisionForAllDriveQueries() throws Exception {
    UUID type = hauler();
    drivePort(type);
    var first = measured(() -> choices.list(UUID.randomUUID()));
    evictions.evictUexPricedMasterData();
    var next = measured(() -> choices.list(UUID.randomUUID()));
    assertThat(next.result().types()).extracting(ShipTypeChoice::id).contains(type);
    assertThat(next.result().types()).isEqualTo(first.result().types());
    assertThat(next.statements()).isPositive().isEqualTo(first.statements() - 4);
    var readOnly = new TransactionTemplate(transactions.getTransactionManager());
    readOnly.setReadOnly(true);
    assertThat(driveStatements(transactions, type)).isEqualTo(3);
    assertThat(driveStatements(readOnly, type)).isOne();
    assertThatThrownBy(() -> catalogue.capableShipTypes().remove(type))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> catalogue.drives().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> catalogue.portsOf(Set.of(type)).get(type).types().entries().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void concurrentFirstReadsShareOneLoad() throws Exception {
    UUID type = hauler();
    var start = new CyclicBarrier(2);
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var one =
          workers.submit(() -> {
            start.await(30, TimeUnit.SECONDS);
            return measured(catalogue::capableShipTypes);
          });
      start.await(30, TimeUnit.SECONDS);
      var other = measured(catalogue::capableShipTypes);
      var first = one.get(30, TimeUnit.SECONDS);
      assertThat(first.result()).contains(type).isSameAs(other.result());
      assertThat(first.statements()).isPositive();
      assertThat(other.statements()).isPositive();
      assertThat(first.statements() + other.statements()).isEqualTo(6);
    }
  }

  @Test
  void aCommitDuringTheBuildDiscardsItsMixedData() throws Exception {
    UUID type = hauler();
    long before = ports.driveRevision();
    try (var race = new LockRace(transactions, jdbc)) {
      var change =
          race.hold(
              null,
              () -> {
                jdbc.execute("LOCK TABLE ship_type_loadout_port IN ACCESS EXCLUSIVE MODE");
                drivePort(type);
                return jdbc.update(
                    "UPDATE ship_type_loadout_port SET types = '{Cooler}' WHERE ship_type_id = ?",
                    type);
              });
      var reading = race.startWaiting(null, catalogue::capableShipTypes);
      assertThat(change.commit()).isOne();
      assertThat(LockRace.finish(reading)).doesNotContain(type);
    }
    assertThat(ports.driveRevision()).isEqualTo(before + 1);
    assertThat(caches.getCache(CacheConfig.QUANTUM_DRIVES_CACHE).get(before)).isNull();
    assertThat(catalogue.portsOf(Set.of(type))).containsEntry(type, QuantumDrivePort.NONE);
  }

  @Test
  void anUncommittedPortNeitherHidesTheFallbackNorPublishesTheWritersView() throws Exception {
    UUID type = hauler();
    Set<UUID> initial = catalogue.capableShipTypes();
    assertThat(initial).contains(type);
    try (var race = new LockRace(transactions, jdbc)) {
      var rolledBack =
          race.holdRolledBack(
              null,
              () -> {
                drivePort(type);
                jdbc.update(
                    "UPDATE ship_type_loadout_port SET types = '{Cooler}' WHERE ship_type_id = ?",
                    type);
                return catalogue.capableShipTypes();
              });
      assertThat(catalogue.capableShipTypes()).isSameAs(initial);
      assertThat(rolledBack.commit()).doesNotContain(type);
    }
    assertThat(catalogue.capableShipTypes()).isSameAs(initial);
    assertThat(removeCapability(type)).isOne();
    assertThat(catalogue.capableShipTypes()).doesNotContain(type);
    drivePort(type);
    assertThat(catalogue.capableShipTypes()).contains(type);
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", type);
    assertThat(catalogue.capableShipTypes()).doesNotContain(type);
  }

  @Test
  void overlappingWritersAdvanceTheRevisionInCommitOrder() throws Exception {
    UUID first = hauler();
    UUID second = hauler();
    try (var race = new LockRace(transactions, jdbc)) {
      var held = race.hold(null, () -> removeCapability(first));
      assertThat(removeCapability(second)).isOne();
      assertThat(catalogue.capableShipTypes()).contains(first).doesNotContain(second);
      assertThat(held.commit()).isOne();
      assertThat(catalogue.capableShipTypes()).doesNotContain(first, second);
    }
  }

  @Test
  void driveCorrectionsAndEligibilityChangesAreVisibleWithoutAnImportAnnouncement() {
    UUID id = committed.gameItem(UUID.randomUUID());
    jdbc.update(
        """
        INSERT INTO game_item (id, name, kind, source_systems, wiki_type)
        VALUES (?, 'Drive cache test', 'GENERIC', 'UEX_ONLY', 'QuantumDrive')
        """,
        id);
    assertThat(drive(id).selectable()).isTrue();
    jdbc.update(
        """
        INSERT INTO game_item_stat (id, game_item_id, property, base_value, source)
        VALUES (?, ?, 'QUANTUM_SPEED', 42, 'P4K')
        """,
        UUID.randomUUID(),
        id);
    assertThat(drive(id).driveSpeed()).isEqualTo(42.0);
    jdbc.update(
        """
        INSERT INTO game_item_fact (id, game_item_id, fact, fact_value, p4k_value_origin)
        VALUES (?, ?, 'QUANTUM_ENGAGE_SPEED', 3, 'UNENCRYPTED')
        """,
        UUID.randomUUID(),
        id);
    assertThat(drive(id).engageSpeed()).isEqualTo(3.0);
    jdbc.update("UPDATE game_item SET unobtainable_since = now() WHERE id = ?", id);
    assertThat(drive(id).selectable()).isFalse();
  }

  private long driveStatements(TransactionTemplate scope, UUID type) {
    ThrowingSupplier<Long> count =
        () ->
            preparedBy(() -> {
              catalogue.capableShipTypes();
              catalogue.portsOf(Set.of(type));
              catalogue.drives();
            });
    return scope.execute(_ -> count.get());
  }

  private QuantumDriveFacts drive(UUID id) {
    return catalogue.drives().stream()
        .filter(row -> row.gameItemId().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private int removeCapability(UUID id) {
    return jdbc.update("UPDATE ship_type SET is_quantum_capable = false WHERE id = ?", id);
  }

  private UUID hauler() {
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Cache hauler " + UUID.randomUUID());
    CommittedTradeMarket.makeHauler(type);
    return committed.shipType(shipTypes.saveAndFlush(type).getId());
  }

  private void drivePort(UUID type) {
    jdbc.update(
        """
        INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, types, flags, port_tags, required_tags)
        VALUES (?, ?, 0, 'drive', '{QuantumDrive.QDRV}', '{}', '{}', '{}')
        """,
        UUID.randomUUID(),
        type);
  }
}
