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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOriginService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Plays an APPLY that merges two twins, the one with the higher ship id first, against a member's
 * bulk change over ships of both types. The merges roll back.
 */
@SpringBootTest
class P4kShipTwinsLockOrderTest {

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private P4kShipTwins twins;
  @Autowired private HangarShipOriginService origins;

  /** Removes the member and the ship types with their ships. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;

  @BeforeEach
  void setUp() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context).withTag("TwinLock" + UUID.randomUUID()).withCommitted(committed);
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void theMergesOfTwoTwinsAndABulkChangeOverBothTypes_doNotDeadlock() throws Exception {
    User member = hangar.user("owner");
    UUID owner = member.getId();
    hangar.ship(member, hangar.shipType("Idris twin", false));
    hangar.ship(member, hangar.shipType("Polaris twin", false));
    List<UUID> ships =
        jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ? ORDER BY id", UUID.class, owner);
    List<UUID> types =
        jdbc.queryForList(
            "SELECT ship_type_id FROM ship WHERE owner_id = ? ORDER BY id DESC", UUID.class, owner);
    List<P4kShipTwins.Twin> found = types.stream().map(this::twin).toList();

    Set<UUID> merged =
        race.whileShipIsAwaited(
            ships.getFirst(),
            LockRace.Caller.of(owner, Roles.KRT_MEMBER),
            () -> origins.bulkChangeOrigin(owner, ships, ShipOrigin.IN_GAME),
            null,
            () -> mergeRolledBack(found));

    assertThat(merged).containsExactlyInAnyOrderElementsOf(types);
    assertThat(jdbc.queryForList("SELECT origin FROM ship WHERE owner_id = ?", String.class, owner))
        .containsOnly(ShipOrigin.IN_GAME.name());
  }

  @Test
  void theMergesWaitForAWriterOfAShipOfASurvivor_beforeTheyWriteAUnit() throws Exception {
    User member = hangar.user("owner");
    UUID retired = hangar.shipType("Idris twin", false).getId();
    ShipType survivor = hangar.shipType("Idris survivor", true);
    UUID ship = hangar.ship(member, survivor).getId();

    LockRace.Held<List<UUID>> writer =
        race.hold(
            null,
            () ->
                jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", UUID.class, ship));
    Future<Set<UUID>> merge =
        race.startWaiting(null, () -> mergeRolledBack(List.of(twin(retired, survivor))));
    writer.commit();

    assertThat(LockRace.finish(merge)).containsExactly(retired);
  }

  private Set<UUID> mergeRolledBack(List<P4kShipTwins.Twin> found) {
    P4kImportContext run = mock(P4kImportContext.class);
    when(run.isApply()).thenReturn(true);
    when(run.getReport()).thenReturn(new P4kImportReport(Set.of()));
    when(run.getShips()).thenReturn(new P4kRunShips(run));
    return transactions.execute(status -> {
      status.setRollbackOnly();
      return twins.merge(found, Map.of(), run);
    });
  }

  private P4kShipTwins.Twin twin(UUID retired) {
    ShipType row = shipTypes.findById(retired).orElseThrow();
    return twin(retired, hangar.shipType(row.getName() + " survivor", true));
  }

  private P4kShipTwins.Twin twin(UUID retired, ShipType survivor) {
    return new P4kShipTwins.Twin(
        shipTypes.findById(retired).orElseThrow(),
        survivor,
        new P4kShipStorePledge(1, "twin", "Twin", null, null),
        ShipTypeMergeReason.WIKI_UUID_IS_P4K_GUID);
  }
}
