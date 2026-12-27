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
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Holds an item, as a P4K APPLY does, while a loadout write that names it is sent: the write is
 * refused before the page gives up and stores nothing once the item is free (REQ-LOADOUT-020).
 */
@SpringBootTest
class BusyItemRefusalTest {

  /** The frontend's socket read timeout, after which the page shows a failure. */
  private static final Duration PAGE_GIVES_UP = Duration.ofSeconds(3);

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutTakeOverService takeOver;
  @Autowired private LoadoutItemHold itemHold;

  /** Removes the members with their ships and loadouts, the ship type and the items. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private User member;
  private UUID ship;
  private UUID item;
  private UUID shared;
  private String code;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("BusyItem" + UUID.randomUUID()).withCommitted(committed);
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    item = parts.otherShield;
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type).getId();
    User owner = hangar.user("owner");
    UUID ownersShip = hangar.ship(owner, parts.type).getId();
    shared =
        loadouts.create(owner.getId(), ownersShip, new LoadoutCreateRequest("Escort", null)).id();
    loadouts.saveEquipment(
        owner.getId(),
        shared,
        new LoadoutEquipmentRequest(
            0L, List.of(EquipmentFixtures.entry(EquipmentFixtures.SHIELD, item)), null, List.of()));
    code = sharing.share(owner.getId(), shared).code();
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void aSharedLoadoutWithABusyItem_isRefused_andIsNotTakenOverLater() throws Exception {
    Throwable refusal =
        refusalWhileTheItemIsHeld(() ->
            takeOver.takeOver(member.getId(), new LoadoutTakeOverRequest(code, ship, "Escort")));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM ship_loadout WHERE ship_id = ?", Long.class, ship))
        .isZero();
    assertBusy(refusal);
  }

  @Test
  void aWriteThatWaitedForItsShip_waitsForItsItemsOnlyAsLongAsTheBoundLeaves() throws Exception {
    Throwable refusal =
        refusalWhileTheItemIsHeld(() ->
            transactions.execute(_ -> {
              awaitThatTheTransactionIsASecondOld();
              long start = System.nanoTime();
              Throwable busy = catchThrowable(() -> itemHold.holdAll(Set.of(item), shared));
              assertThat(Duration.ofNanos(System.nanoTime() - start))
                  .isLessThan(LockWaitBound.MEMBER_WRITE);
              throw (RuntimeException) busy;
            }));

    assertBusy(refusal);
  }

  private void awaitThatTheTransactionIsASecondOld() {
    await()
        .pollInSameThread()
        .pollInterval(Duration.ofMillis(20))
        .until(() ->
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT clock_timestamp() - transaction_timestamp() > interval '1 second'",
                    Boolean.class)));
  }

  /**
   * Sends a write while another transaction holds the item, waits as long as the page does, then
   * frees the item and lets a write that still waits end.
   *
   * @param write the write, which opens its own transaction
   * @return what the page got: the refusal, or a timeout when there was no answer in time
   * @throws Exception when the item could not be held
   */
  private Throwable refusalWhileTheItemIsHeld(@NotNull Supplier<?> write) throws Exception {
    LockRace.Held<?> holder =
        race.hold(
            null,
            () -> jdbc.queryForList("SELECT id FROM game_item WHERE id = ? FOR UPDATE", item));
    Future<?> sent = race.start(LockRace.Caller.of(member.getId(), Roles.KRT_MEMBER), write);
    Throwable answer =
        catchThrowable(() -> sent.get(PAGE_GIVES_UP.toMillis(), TimeUnit.MILLISECONDS));
    holder.commit();
    catchThrowable(() -> LockRace.finish(sent));
    return answer;
  }

  private static void assertBusy(@NotNull Throwable refusal) {
    assertThat(refusal)
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(PessimisticLockingFailureException.class);
  }
}
