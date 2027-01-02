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
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue.OfferedShipType;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.DriveKnowledge;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipTypeChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.web.RouteChoicesController;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.function.ThrowingSupplier;
import tools.jackson.databind.json.JsonMapper;

/** Reuse and transactional visibility of public drive data (REQ-TRADE-017). */
@SpringBootTest
class QuantumDriveReuseIntegrationTest {

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @Autowired private QuantumDriveCatalogue catalogue;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private ShipTypeLoadoutPortRepository ports;
  @Autowired private RouteChoicesController choices;
  @Autowired private TradeRouteCatalogueReader exchange;
  @Autowired private JsonMapper json;
  @Autowired private CacheManager caches;
  @Autowired private MasterDataCacheEvictionService evictions;

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  @WithMockUser(roles = Roles.KRT_MEMBER)
  void controllerKeepsTheSameJsonUntilAPortCorrectionInvalidatesTheProjection(boolean summary)
      throws Exception {
    UUID type = hauler();
    drivePort(type);
    UUID fallback = hauler();
    ShipType seeded = shipTypes.findById(type).orElseThrow();
    UUID member = UUID.randomUUID();
    var first = measured(() -> choices.readRouteShipChoices(member, summary));
    evictions.evictUexPricedMasterData();
    var next = measured(() -> choices.readRouteShipChoices(UUID.randomUUID(), summary));
    assertThat(first.result().own()).isEmpty();
    assertThat(first.result().types())
        .contains(new ShipTypeChoice(type, seeded.getName(), null, 100, DriveKnowledge.UNKNOWN));
    assertThat(json.writeValueAsString(next.result()))
        .isEqualTo(json.writeValueAsString(first.result()));
    // The revision, type metadata, member's hangar and patch label remain live.
    assertThat(next.statements()).isEqualTo(4);
    assertThat(first.statements()).isEqualTo(next.statements() + 4);

    assertThat(replaceWithCooler(type)).isOne();
    var changed = measured(() -> choices.readRouteShipChoices(member, summary));
    assertThat(changed.statements()).isEqualTo(first.statements());
    assertThat(changed.result().types())
        .extracting(ShipTypeChoice::id)
        .contains(fallback)
        .doesNotContain(type);
    assertThat(json.writeValueAsString(changed.result()))
        .isNotEqualTo(json.writeValueAsString(first.result()));
  }

  @Test
  void repeatedDriveAndSupportReadsShareOneRevision() {
    UUID type = hauler();
    drivePort(type);
    ShipType seeded = shipTypes.findById(type).orElseThrow();
    assertThat(catalogue.supportOf(seeded)).isEqualTo(QuantumDriveSupport.KNOWN_PORT);
    var readOnly = new TransactionTemplate(transactions.getTransactionManager());
    readOnly.setReadOnly(true);
    assertThat(driveStatements(transactions, seeded)).isEqualTo(4);
    assertThat(driveStatements(readOnly, seeded)).isOne();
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
                return replaceWithCooler(type);
              });
      var reading = race.startWaiting(null, catalogue::capableShipTypes);
      assertThat(change.commit()).isOne();
      assertThat(LockRace.finish(reading)).doesNotContain(type);
    }
    assertThat(ports.driveRevision()).isEqualTo(before + 1);
    assertThat(caches.getCache(CacheConfig.QUANTUM_DRIVES_CACHE).get(before)).isNull();
    assertThat(catalogue.portsOf(Set.of(type))).containsEntry(type, QuantumDrivePort.NONE);
    assertThat(catalogue.supportOf(shipTypes.findById(type).orElseThrow()))
        .isEqualTo(QuantumDriveSupport.NONE);
  }

  @Test
  void anUncommittedPortNeitherHidesTheFallbackNorPublishesTheWritersView() throws Exception {
    UUID type = hauler();
    ShipType seeded = shipTypes.findById(type).orElseThrow();
    Set<UUID> initial = catalogue.capableShipTypes();
    assertThat(catalogue.supportOf(seeded)).isEqualTo(QuantumDriveSupport.UNKNOWN_DRIVE);
    assertThat(initial).contains(type);
    try (var race = new LockRace(transactions, jdbc)) {
      var rolledBack =
          race.holdRolledBack(
              null,
              () -> {
                drivePort(type);
                replaceWithCooler(type);
                return catalogue.capableShipTypes();
              });
      assertThat(catalogue.capableShipTypes()).isSameAs(initial);
      assertThat(rolledBack.commit()).doesNotContain(type);
    }
    assertThat(catalogue.capableShipTypes()).isSameAs(initial);
    assertThat(removeCapability(type)).isOne();
    assertThat(catalogue.supportOf(seeded)).isEqualTo(QuantumDriveSupport.NONE);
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
  void exchangeRefreshesFactoryDrivesWithoutAnImportAnnouncement() {
    UUID type = hauler();
    drivePort(type);
    UUID drive = addDrive();
    var first = exchange.current();
    assertThat(first.shipTypes()).contains(new OfferedShipType(type, 100, null));
    assertThat(exchange.current()).isSameAs(first);

    transactions.executeWithoutResult(status -> {
      setFactoryDrive(type, drive);
      assertThat(exchange.current().shipTypes()).contains(new OfferedShipType(type, 100, drive));
      status.setRollbackOnly();
    });
    assertThat(exchange.current()).isSameAs(first);

    setFactoryDrive(type, drive);
    var changed = exchange.current();
    assertThat(changed.dataVersion()).isEqualTo(first.dataVersion());
    assertThat(changed.shipTypes()).contains(new OfferedShipType(type, 100, drive));
    assertThat(exchange.current()).isSameAs(changed);
  }

  @Test
  void driveCorrectionsAndEligibilityChangesAreVisibleWithoutAnImportAnnouncement() {
    UUID id = addDrive();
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

  private long driveStatements(TransactionTemplate scope, ShipType type) {
    ThrowingSupplier<Long> count =
        () ->
            preparedBy(() -> {
              catalogue.capableShipTypes();
              catalogue.portsOf(Set.of(type.getId()));
              catalogue.drives();
              assertThat(catalogue.supportOf(type)).isEqualTo(QuantumDriveSupport.KNOWN_PORT);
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

  private UUID addDrive() {
    UUID id = committed.gameItem(UUID.randomUUID());
    jdbc.update(
        """
        INSERT INTO game_item (id, name, kind, source_systems, wiki_type)
        VALUES (?, 'Drive cache test', 'GENERIC', 'UEX_ONLY', 'QuantumDrive')
        """,
        id);
    return id;
  }

  private void setFactoryDrive(UUID type, UUID drive) {
    jdbc.update(
        "UPDATE ship_type_loadout_port SET game_item_id = ? WHERE ship_type_id = ?", drive, type);
  }

  private int replaceWithCooler(UUID type) {
    return jdbc.update(
        "UPDATE ship_type_loadout_port SET types = '{Cooler}' WHERE ship_type_id = ?", type);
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
