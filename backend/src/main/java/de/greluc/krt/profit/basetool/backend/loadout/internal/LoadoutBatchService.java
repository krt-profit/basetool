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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Turns the refusal of one write into an outcome, so the caller's transaction goes on.
 *
 * <p>It holds commands of its own that no transaction proxy wraps: an exception that crosses such a
 * proxy marks the whole transaction for rollback, even when it is caught afterwards.
 */
@Component
class LoadoutBatchService implements LoadoutBatch {

  private final LoadoutCommands commands;
  private final LoadoutNoteCommands notes;
  private final ActiveLoadoutRepository marks;
  private final LoadoutItemHold itemHold;
  private final LockWaitBound waitBound;

  /**
   * Builds the commands from the services the web's commands use as well.
   *
   * @param loadouts creates, copies, relabels and deletes loadouts
   * @param drafts creates loadouts with their slots
   * @param equipment saves slots and paint
   * @param moves moves entries
   * @param activeLoadouts marks the active loadout
   * @param liveSync tells the hangar room of a change
   * @param noteService writes the private notes
   * @param marks locks the active marks
   * @param itemHold holds the items
   * @param waitBound bounds the wait for marks and items
   */
  LoadoutBatchService(
      @NotNull LoadoutService loadouts,
      @NotNull LoadoutDraftService drafts,
      @NotNull LoadoutEquipmentService equipment,
      @NotNull LoadoutMoveService moves,
      @NotNull ActiveLoadoutService activeLoadouts,
      @NotNull LoadoutLiveSync liveSync,
      @NotNull LoadoutNoteService noteService,
      @NotNull ActiveLoadoutRepository marks,
      @NotNull LoadoutItemHold itemHold,
      @NotNull LockWaitBound waitBound) {
    commands =
        new LoadoutCommandService(loadouts, drafts, equipment, moves, activeLoadouts, liveSync);
    notes = new LoadoutNoteCommandService(noteService);
    this.marks = marks;
    this.itemHold = itemHold;
    this.waitBound = waitBound;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void holdMarks(@NotNull Collection<UUID> shipIds) {
    if (!shipIds.isEmpty()) {
      marks.holdAllOf(shipIds);
    }
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void hold(@NotNull Collection<UUID> shipIds, @NotNull Collection<UUID> itemIds) {
    waitBound.within(
        LockWaitBound.MEMBER_WRITE,
        () -> holdMarks(shipIds),
        () -> itemHold.hold(Set.copyOf(itemIds)));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public <T> @NotNull LoadoutAttempt<T> attempt(@NotNull Function<LoadoutCommands, T> write) {
    return outcomeOf(commands, write);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public <T> @NotNull LoadoutAttempt<T> attemptNote(
      @NotNull Function<LoadoutNoteCommands, T> write) {
    return outcomeOf(notes, write);
  }

  private static <C, T> @NotNull LoadoutAttempt<T> outcomeOf(
      @NotNull C commands, @NotNull Function<C, T> write) {
    try {
      return new LoadoutAttempt.Stored<>(write.apply(commands));
    } catch (LoadoutRefusedException refusal) {
      return outcome(
          refusal, new LoadoutAttempt.Refused<>(refusal.getProblemCode(), refusal.getSlots()));
    } catch (NotFoundException missing) {
      return outcome(missing, new LoadoutAttempt.Missing<>());
    } catch (ObjectOptimisticLockingFailureException stale) {
      return outcome(stale, new LoadoutAttempt.Stale<>());
    }
  }

  /**
   * Answers with an outcome while the transaction can still commit.
   *
   * @param cause what ended the write
   * @param outcome the outcome it stands for
   * @param <T> what the write answers with
   * @return the outcome
   * @throws RuntimeException the cause, when it has already ended the caller's transaction
   */
  private static <T> @NotNull LoadoutAttempt<T> outcome(
      @NotNull RuntimeException cause, @NotNull LoadoutAttempt<T> outcome) {
    if (TransactionAspectSupport.currentTransactionStatus().isRollbackOnly()) {
      throw cause;
    }
    return outcome;
  }
}
