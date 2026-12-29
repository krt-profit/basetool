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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.WaitingWriters.TIMEOUT_SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueReconciliationBusyException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * A write that names an item a merge retires waits for the merge without holding what the merge
 * locks, so the merge finishes: a save and a copy are refused as stale, an undo leaves the item
 * out. A merge that meets a loadout another write holds gives up instead of waiting
 * (REQ-LOADOUT-015, REQ-LOADOUT-019, REQ-LOADOUT-020).
 */
@SpringBootTest
class LoadoutItemMergeRaceTest {

  private static final String AFT = "hardpoint_shield_aft";

  @Autowired private LoadoutItemReassignment participant;
  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutBatch batch;
  @Autowired private LoadoutMementos mementos;
  @Autowired private GameItemRepository items;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private EquipmentFixtures parts;
  private User member;
  private UUID ship;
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
    ship = hangar.ship(member, parts.type).getId();
    loadout = commands.create(member.getId(), ship, new LoadoutCreateRequest("Escort", null)).id();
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

  @Test
  void aCopyOfALoadoutThatNamesTheRetiredItem_isStale_andStoresNothing() throws Exception {
    save(0, EquipmentFixtures.entry(EquipmentFixtures.SHIELD, parts.otherShield));

    assertRefusedAsStale(() ->
        commands
            .copy(member.getId(), loadout, new LoadoutCopyRequest("Escort 2"), NotesAccess.GRANTED)
            .loadout());

    assertThat(loadouts.view(member.getId(), ship).loadouts()).hasSize(1);
    assertThat(service.view(member.getId(), loadout).entries())
        .containsExactly(EquipmentFixtures.stored(EquipmentFixtures.SHIELD, survivor));
  }

  @Test
  void aRetiredItemInABatch_leavesTheOtherWritesOfTheTransaction() throws Exception {
    AtomicReference<LoadoutAttempt<?>> stale = new AtomicReference<>();

    againstMerge(() ->
            transactions.executeWithoutResult(_ -> {
              stale.set(
                  batch.attempt(c ->
                      c.saveEquipment(
                          member.getId(),
                          loadout,
                          new LoadoutEquipmentRequest(
                              0L,
                              List.of(EquipmentFixtures.entry(AFT, parts.otherShield)),
                              null,
                              List.of()))));
              batch.attempt(
                  c -> c.create(member.getId(), ship, new LoadoutCreateRequest("Second", null)));
            }))
        .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

    assertThat(stale.get()).isEqualTo(new LoadoutAttempt.Stale<>());
    assertThat(loadouts.view(member.getId(), ship).loadouts()).hasSize(2);
  }

  @Test
  void aMergeThatMeetsAHeldLoadout_isBusy_andNeverDeadlocksWithAWriteOfSeveralLoadouts() {
    save(0, EquipmentFixtures.entry(EquipmentFixtures.SHIELD, parts.otherShield));
    UUID second =
        commands.create(member.getId(), ship, new LoadoutCreateRequest("Second", null)).id();
    LoadoutEquipmentRequest naming =
        new LoadoutEquipmentRequest(
            0L, List.of(EquipmentFixtures.entry(AFT, parts.otherShield)), null, List.of());

    try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
      transactions.executeWithoutResult(_ -> {
        batch.attempt(c ->
            c.changeLabel(member.getId(), loadout, new LoadoutLabelRequest("Renamed", null, 0L)));
        Future<?> merge = pool.submit(this::moveOntoTheSurvivor);

        assertThatThrownBy(() -> merge.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            .hasCauseInstanceOf(CatalogueReconciliationBusyException.class);
        assertThat(batch.attempt(c -> c.saveEquipment(member.getId(), second, naming)))
            .isInstanceOf(LoadoutAttempt.Stored.class);
      });
    }
    moveOntoTheSurvivor();

    assertThat(service.view(member.getId(), loadout).entries())
        .containsExactly(EquipmentFixtures.stored(EquipmentFixtures.SHIELD, survivor));
    assertThat(service.view(member.getId(), second).entries())
        .containsExactly(EquipmentFixtures.stored(AFT, survivor));
  }

  @Test
  void anUndoThatRestoresTheRetiredItem_leavesItOut() throws Exception {
    save(
        0,
        EquipmentFixtures.entry(EquipmentFixtures.SHIELD, parts.otherShield),
        EquipmentFixtures.entry(AFT, survivor));
    JsonNode captured = transactions.execute(_ -> mementos.capture(ship));
    commands.delete(member.getId(), loadout);

    againstMerge(() ->
            transactions.executeWithoutResult(
                _ -> mementos.restore(ship, Objects.requireNonNull(captured))))
        .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

    UUID restored = loadouts.view(member.getId(), ship).loadouts().getFirst().id();
    assertThat(service.view(member.getId(), restored).entries())
        .containsExactly(EquipmentFixtures.stored(AFT, survivor));
  }

  private void moveOntoTheSurvivor() {
    transactions.executeWithoutResult(_ -> {
      items.lockReconciliationRows(List.of(parts.otherShield, survivor));
      participant.reassignGameItem(parts.otherShield, survivor);
    });
  }

  private void assertRefusedAsStale(long version, SlotEntryRequest... entries) throws Exception {
    assertRefusedAsStale(() -> save(version, entries));
  }

  private void assertRefusedAsStale(Runnable write) throws Exception {
    Future<?> refused = againstMerge(write);
    assertThatThrownBy(() -> refused.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  /**
   * Starts a merge, lets a write run into its lock and finishes the merge.
   *
   * @param write the write
   * @return the finished write
   */
  private Future<?> againstMerge(Runnable write) throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> merge = pool.submit(() -> merge(locked));
      assertThat(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
      Future<?> written = pool.submit(write);

      merge.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      return written;
    }
  }

  private void merge(CountDownLatch locked) {
    transactions.executeWithoutResult(_ -> {
      items.lockReconciliationRows(List.of(parts.otherShield, survivor));
      locked.countDown();
      WaitingWriters.awaitOne(jdbc);
      participant.reassignGameItem(parts.otherShield, survivor);
      jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);
      jdbc.update("DELETE FROM game_item WHERE id = ?", parts.otherShield);
    });
  }

  private void save(long version, SlotEntryRequest... entries) {
    commands.saveEquipment(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(version, List.of(entries), null, List.of()));
  }
}
