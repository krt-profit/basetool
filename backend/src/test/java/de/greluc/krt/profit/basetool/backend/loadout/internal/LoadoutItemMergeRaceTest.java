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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A save that meets an item merge waits for it without holding its loadout, so the merge finishes
 * and the save is refused as stale (REQ-LOADOUT-015, REQ-LOADOUT-020).
 */
@SpringBootTest
class LoadoutItemMergeRaceTest {

  private static final int TIMEOUT_SECONDS = 30;
  private static final String AFT = "hardpoint_shield_aft";

  @Autowired private LoadoutItemReassignment participant;
  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private GameItemRepository items;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private EquipmentFixtures parts;
  private User member;
  private UUID loadout;
  private UUID survivor;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context)
            .withTag("MergeRace" + UUID.randomUUID())
            .withCommitted(committed);
    parts = new EquipmentFixtures(context, hangar);
    parts.shipPort(null, AFT, "Shield", 1, null);
    survivor = parts.item("Survivor", "Shield", 1);
    parts.recordIn(committed);
    member = hangar.user("member");
    loadout =
        loadouts
            .create(
                member.getId(),
                hangar.ship(member, parts.type).getId(),
                new LoadoutCreateRequest("Escort", null))
            .id();
  }

  @Test
  void aSaveOfALoadoutThatNamesTheRetiredItem_isStale_andTheEntryMoves() throws Exception {
    save(0, EquipmentFixtures.entry(EquipmentFixtures.SHIELD, parts.otherShield));

    assertRefusedAsStale(
        1,
        EquipmentFixtures.entry(EquipmentFixtures.SHIELD, parts.otherShield),
        EquipmentFixtures.entry(AFT, parts.otherShield));

    LoadoutEquipmentDto stored = service.view(member.getId(), loadout);
    assertThat(stored.entries())
        .containsExactly(EquipmentFixtures.stored(EquipmentFixtures.SHIELD, survivor));
    assertThat(stored.equipmentVersion()).isEqualTo(2);
  }

  @Test
  void aSaveThatNamesTheRetiredItemForTheFirstTime_isStale_andStoresNothing() throws Exception {
    assertRefusedAsStale(0, EquipmentFixtures.entry(AFT, parts.otherShield));

    LoadoutEquipmentDto stored = service.view(member.getId(), loadout);
    assertThat(stored.entries()).isEmpty();
    assertThat(stored.equipmentVersion()).isZero();
  }

  /**
   * Starts a merge, lets a save run into its lock and finishes the merge.
   *
   * @param version the counter the save echoes
   * @param entries what the save sets
   */
  private void assertRefusedAsStale(long version, SlotEntryRequest... entries) throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> merge = pool.submit(() -> merge(locked));
      assertThat(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
      Future<?> save = pool.submit(() -> save(version, entries));

      merge.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      assertThatThrownBy(() -> save.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class)
          .hasCauseInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
  }

  private void merge(CountDownLatch locked) {
    transactions.executeWithoutResult(_ -> {
      items.lockReconciliationRows(List.of(parts.otherShield, survivor));
      locked.countDown();
      Integer self = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
      Awaitility.await("the save waits for the merge")
          .pollInSameThread()
          .pollInterval(Duration.ofMillis(20))
          .atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
          .until(() ->
              Boolean.TRUE.equals(
                  jdbc.queryForObject(
                      "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted"
                          + " AND ? = ANY(pg_blocking_pids(pid)))",
                      Boolean.class,
                      self)));
      participant.reassignGameItem(parts.otherShield, survivor);
      jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);
      jdbc.update("DELETE FROM game_item WHERE id = ?", parts.otherShield);
    });
  }

  private void save(long version, SlotEntryRequest... entries) {
    service.save(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(version, List.of(entries), null, List.of()));
  }
}
