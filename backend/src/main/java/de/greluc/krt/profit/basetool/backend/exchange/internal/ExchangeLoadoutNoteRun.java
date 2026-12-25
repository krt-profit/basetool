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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Effects;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Execution;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Outcome;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutNoteRun.NoteWrite;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt.Stored;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The run of one set of note ops, each decided on what the earlier ones left (REQ-LXCH-007). It
 * writes in a dry run as well, which the caller rolls back.
 */
@RequiredArgsConstructor
final class ExchangeLoadoutNoteRun implements Execution<NoteWrite> {

  private final ExchangeCaller caller;
  private final UUID batchId;
  private final boolean dryRun;
  private final LoadoutBatch batch;
  private final ExchangeJournalService journal;
  private final ExchangeLiveSync liveSync;

  /**
   * One op and the loadout it belongs to.
   *
   * @param loadoutId the loadout
   * @param name the loadout's name, for the member's list of the client's writes
   * @param op the op
   */
  record NoteWrite(@NotNull UUID loadoutId, @NotNull String name, @NotNull Op op) {}

  /**
   * What the journal keeps of a note.
   *
   * @param loadoutId the loadout
   * @param name the loadout's name
   */
  private record Journaled(@NotNull UUID loadoutId, @NotNull String name) {}

  @Override
  public @NotNull Outcome run(@NotNull NoteWrite write) {
    if (write.op().deletes()) {
      return delete(write);
    }
    return write.op().noteId() == null ? create(write) : change(write);
  }

  @Override
  public @NotNull Effects effects() {
    return Effects.NONE;
  }

  @Override
  public void announce() {
    liveSync.loadoutsChanged(caller.member());
  }

  private @NotNull Outcome create(@NotNull NoteWrite write) {
    LoadoutNoteCreateRequest request =
        new LoadoutNoteCreateRequest(
            Objects.requireNonNull(write.op().slot()), Objects.requireNonNull(write.op().text()));
    LoadoutAttempt<LoadoutNoteDto> attempt =
        batch.attemptNote(notes -> notes.create(caller.member(), write.loadoutId(), request));
    if (!(attempt instanceof Stored<LoadoutNoteDto>(LoadoutNoteDto created))) {
      return refused(attempt);
    }
    record(
        ExchangeJournalAction.LOADOUT_NOTE_SET,
        Objects.requireNonNull(created).id(),
        null,
        journaled(write));
    return Outcome.APPLIED;
  }

  private @NotNull Outcome change(@NotNull NoteWrite write) {
    UUID noteId = Objects.requireNonNull(write.op().noteId());
    long seen = Objects.requireNonNull(write.op().version());
    LoadoutNoteRequest request =
        new LoadoutNoteRequest(Objects.requireNonNull(write.op().text()), seen);
    LoadoutAttempt<LoadoutNoteDto> attempt =
        batch.attemptNote(
            notes -> notes.change(caller.member(), write.loadoutId(), noteId, request));
    if (!(attempt instanceof Stored<LoadoutNoteDto>(LoadoutNoteDto changed))) {
      return refused(attempt);
    }
    if (Objects.requireNonNull(changed).version() == seen) {
      return Outcome.UNCHANGED;
    }
    record(ExchangeJournalAction.LOADOUT_NOTE_SET, noteId, journaled(write), journaled(write));
    return Outcome.APPLIED;
  }

  private @NotNull Outcome delete(@NotNull NoteWrite write) {
    UUID noteId = Objects.requireNonNull(write.op().noteId());
    long seen = Objects.requireNonNull(write.op().version());
    LoadoutAttempt<UUID> attempt =
        batch.attemptNote(notes -> {
          notes.delete(caller.member(), write.loadoutId(), noteId, seen);
          return noteId;
        });
    if (!(attempt instanceof Stored<UUID>)) {
      return refused(attempt);
    }
    record(ExchangeJournalAction.LOADOUT_NOTE_DELETE, noteId, journaled(write), null);
    return Outcome.APPLIED;
  }

  private static @NotNull Outcome refused(@NotNull LoadoutAttempt<?> attempt) {
    return switch (attempt) {
      case LoadoutAttempt.Missing<?> _ ->
          new Outcome(ExchangeOps.UNMATCHED, ExchangeReasons.UNMATCHED);
      case LoadoutAttempt.Stale<?> _ -> Outcome.versionConflict(null);
      case LoadoutAttempt.Refused<?> refused ->
          Outcome.rejectedSlots(ExchangeLoadoutReasons.of(refused.code()), refused.slots());
      case Stored<?> _ -> throw new IllegalArgumentException("The attempt stored its write");
    };
  }

  private static @NotNull Journaled journaled(@NotNull NoteWrite write) {
    return new Journaled(write.loadoutId(), write.name());
  }

  private void record(
      @NotNull ExchangeJournalAction action,
      @NotNull UUID noteId,
      @Nullable Journaled before,
      @Nullable Journaled after) {
    if (!dryRun) {
      journal.record(caller, batchId, action, noteId.toString(), after == null, before, after);
    }
  }
}
