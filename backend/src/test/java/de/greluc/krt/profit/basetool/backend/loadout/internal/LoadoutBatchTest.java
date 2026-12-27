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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSeen;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One refused write of a batch leaves the others of the caller's committed transaction in place
 * (REQ-LOADOUT-025, REQ-LXCH-006).
 */
@SpringBootTest
class LoadoutBatchTest {

  @Autowired private LoadoutBatch batch;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ActiveLoadoutRepository marks;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @Autowired private ApplicationContext context;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private EquipmentFixtures parts;
  private UUID member;
  private UUID ship;
  private UUID loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Batch" + UUID.randomUUID()).withCommitted(committed);
    parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    User owner = hangar.user("member");
    member = owner.getId();
    ship = hangar.ship(owner, parts.type).getId();
    loadout = commands.create(member, ship, new LoadoutCreateRequest("Escort", null)).id();
  }

  @Test
  void aRefusedWrite_leavesTheOthersOfTheTransaction() {
    LoadoutAttempt<LoadoutDto> refused =
        betweenTwoOthers(c -> c.create(member, ship, new LoadoutCreateRequest("ESCORT", null)));

    assertThat(refused)
        .isEqualTo(new LoadoutAttempt.Refused<>(LoadoutProblemCode.LOADOUT_NAME_TAKEN, List.of()));
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aWriteToAnUnknownLoadout_leavesTheOthersOfTheTransaction() {
    LoadoutAttempt<LoadoutDto> missing =
        betweenTwoOthers(c -> c.changeLabel(member, UUID.randomUUID(), racing(0)));

    assertThat(missing).isEqualTo(new LoadoutAttempt.Missing<>());
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aStaleWrite_leavesTheOthersOfTheTransaction() {
    LoadoutAttempt<LoadoutDto> stale =
        betweenTwoOthers(c -> c.changeLabel(member, loadout, racing(7)));

    assertThat(stale).isEqualTo(new LoadoutAttempt.Stale<>());
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aSaveWithRefusedSlots_namesThem_andWritesNoneOfItsSlots() {
    LoadoutAttempt<?> refused =
        betweenTwoOthers(c ->
            c.saveEquipment(
                member,
                loadout,
                new LoadoutEquipmentRequest(
                    0L,
                    List.of(
                        entry(NOSE_GUN, parts.shield),
                        entry(SHIELD, parts.gun),
                        entry(NOSE, parts.otherTurret)),
                    null,
                    List.of())));

    assertThat(refused).isInstanceOf(LoadoutAttempt.Refused.class);
    assertThat(equipment.view(member, loadout).entries()).isEmpty();
    assertThat(equipment.view(member, loadout).equipmentVersion()).isZero();
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aStaleActiveMark_leavesTheOthersOfTheTransaction() {
    LoadoutAttempt<?> stale =
        betweenTwoOthers(c -> c.changeActive(member, ship, new ActiveLoadoutRequest(loadout, 3L)));

    assertThat(stale).isEqualTo(new LoadoutAttempt.Stale<>());
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aMarkThatAnotherWriterClearsMeanwhile_isStale_andLeavesTheOthersOfTheTransaction()
      throws Exception {
    commands.changeActive(member, ship, new ActiveLoadoutRequest(loadout, 0L));
    CountDownLatch cleared = new CountDownLatch(1);

    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> reset =
          pool.submit(() ->
              transactions.executeWithoutResult(_ -> {
                marks.lockMarkedOf(List.of(ship)).forEach(ActiveLoadout::clear);
                cleared.countDown();
                WaitingWriters.awaitOne(jdbc);
              }));
      assertThat(cleared.await(WaitingWriters.TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
      LoadoutAttempt<?> stale =
          betweenTwoOthers(c -> c.changeActive(member, ship, new ActiveLoadoutRequest(null, 1L)));
      reset.get(WaitingWriters.TIMEOUT_SECONDS, TimeUnit.SECONDS);

      assertThat(stale).isEqualTo(new LoadoutAttempt.Stale<>());
    }
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aRefusedNote_leavesTheOthersOfTheTransaction() {
    List<LoadoutAttempt<?>> attempts =
        transactions.execute(_ ->
            List.of(
                batch.attemptNote(
                    n -> n.create(member, loadout, new LoadoutNoteCreateRequest(SHIELD, "one"))),
                batch.attemptNote(
                    n -> n.create(member, loadout, new LoadoutNoteCreateRequest("nowhere", "two"))),
                batch.attemptNote(n ->
                    n.change(
                        member, loadout, UUID.randomUUID(), new LoadoutNoteRequest("three", 0L))),
                batch.attemptNote(
                    n -> n.create(member, loadout, new LoadoutNoteCreateRequest(SHIELD, "four"))),
                batch.attemptNote(
                    n -> n.create(member, loadout, new LoadoutNoteCreateRequest(NOSE, "five")))));

    assertThat(attempts.get(1))
        .isEqualTo(
            new LoadoutAttempt.Refused<>(
                LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE, List.of("nowhere")));
    assertThat(attempts.get(2)).isEqualTo(new LoadoutAttempt.Missing<>());
    assertThat(attempts.get(3)).isEqualTo(new LoadoutAttempt.Stale<>());
    assertThat(notes.view(member, loadout).notes())
        .extracting(note -> note.text())
        .containsExactlyInAnyOrder("one", "five");
  }

  @Test
  void aMoveToASlotThatRefusesThePart_leavesTheEntry_andTheOthersOfTheTransaction() {
    commands.saveEquipment(
        member,
        loadout,
        new LoadoutEquipmentRequest(
            0L, List.of(entry(SHIELD, parts.otherShield)), null, List.of()));

    LoadoutAttempt<?> refused =
        betweenTwoOthers(c ->
            c.moveEntry(
                member,
                loadout,
                new LoadoutMoveRequest(1L, SHIELD, NOSE, true),
                NotesAccess.GRANTED));

    assertThat(refused)
        .isEqualTo(
            new LoadoutAttempt.Refused<>(
                LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT, List.of(NOSE)));
    assertThat(equipment.view(member, loadout).entries())
        .extracting(SlotEntryDto::slot)
        .containsExactly(SHIELD);
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");
  }

  @Test
  void aStaleDeletion_leavesEverything_andACurrentOneTakesOnlyItsLoadout() {
    assertThat(betweenTwoOthers(c -> deleted(c, 7))).isEqualTo(new LoadoutAttempt.Stale<>());
    assertThat(names()).containsExactlyInAnyOrder("Escort", "First", "Last");

    assertThat(transactions.<LoadoutAttempt<?>>execute(_ -> batch.attempt(c -> deleted(c, 0))))
        .isInstanceOf(LoadoutAttempt.Stored.class);
    assertThat(names()).containsExactlyInAnyOrder("First", "Last");
  }

  @Test
  void aRefusalInATransactionThatCannotCommit_isRaisedAgain() {
    transactions.executeWithoutResult(status -> {
      status.setRollbackOnly();
      transactions.executeWithoutResult(TransactionStatus::setRollbackOnly);
      assertThatThrownBy(() -> create("ESCORT")).isInstanceOf(LoadoutRefusedException.class);
    });
    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void anAttempt_needsTheTransactionOfItsCaller() {
    assertThatThrownBy(() ->
            batch.attempt(c -> c.create(member, ship, new LoadoutCreateRequest("First", null))))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(names()).containsExactly("Escort");
  }

  /**
   * Runs one write between two that succeed, in one committed transaction.
   *
   * @param write the write
   * @param <T> what it answers with
   * @return its outcome
   */
  private <T> @NotNull LoadoutAttempt<T> betweenTwoOthers(
      @NotNull Function<LoadoutCommands, T> write) {
    return transactions.execute(_ -> {
      assertThat(create("First")).isInstanceOf(LoadoutAttempt.Stored.class);
      LoadoutAttempt<T> attempt = batch.attempt(write);
      assertThat(create("Last")).isInstanceOf(LoadoutAttempt.Stored.class);
      return attempt;
    });
  }

  private @NotNull LoadoutAttempt<LoadoutDto> create(@NotNull String name) {
    return batch.attempt(c -> c.create(member, ship, new LoadoutCreateRequest(name, null)));
  }

  private boolean deleted(@NotNull LoadoutCommands write, long labelVersion) {
    write.deleteUnchanged(member, loadout, new LoadoutSeen(labelVersion, 0L));
    return true;
  }

  private static @NotNull LoadoutLabelRequest racing(long seen) {
    return new LoadoutLabelRequest("Racing", null, seen);
  }

  private @NotNull List<String> names() {
    return loadouts.view(member, ship).loadouts().stream().map(LoadoutDto::name).toList();
  }
}
