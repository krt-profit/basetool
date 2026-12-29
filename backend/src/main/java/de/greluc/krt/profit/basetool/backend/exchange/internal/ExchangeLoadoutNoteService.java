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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutNoteRun.NoteWrite;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Reads and changes the private notes of a member's loadout for a client with the right to them
 * (REQ-LXCH-007). The writes go through the loadout module and are journaled without the text, for
 * the mass-change guard alone: no undo touches a note, and no audit row tells of one.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoadoutNoteService
    implements ExchangeChangeSetAdapter<ExchangeLoadoutNotesChange, NoteWrite> {

  private final LoadoutNoteCommands notes;
  private final LoadoutBatch batch;
  private final LoadoutStateReader states;
  private final ShipCommands shipCommands;
  private final MemberLoadoutReader loadouts;
  private final ExchangeMassChangeGuard guard;
  private final ExchangeJournalService journal;
  private final ExchangeLiveSync liveSync;
  private final ExchangeHangarMetrics metrics;
  private final ExchangeChangeSetRunner runner;

  /**
   * Lists the notes of one of the member's loadouts and counts it as a read of the client.
   *
   * @param caller the client and member
   * @param loadoutId the loadout
   * @return its notes
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeLoadoutNoteListDto read(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    List<ExchangeLoadoutNoteListDto.Note> found =
        notes.view(caller.member(), loadoutId).notes().stream()
            .map(note ->
                new ExchangeLoadoutNoteListDto.Note(
                    note.id().toString(),
                    note.slot(),
                    note.text(),
                    note.version(),
                    note.withoutSlot()))
            .toList();
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOADOUT_NOTES);
    return new ExchangeLoadoutNoteListDto(loadoutId.toString(), found);
  }

  /**
   * Applies one change set in one transaction, or tells what it would do.
   *
   * @param caller the client, installation and member
   * @param changes the loadout and the ops
   * @return the counts and the detail of every op that was not applied
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   * @throws BadRequestException when an op lacks a field its kind needs; nothing is written then
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto apply(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutNotesChange changes) {
    ExchangeChangeResultDto result = runner.run(caller, this, changes, true);
    if (changes.dryRun()) {
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }
    return result;
  }

  /**
   * Applies a change set the member confirmed after the mass-change guard held it back, without
   * asking the guard again (REQ-XCH-021).
   *
   * @param caller the client, installation and member the change set was staged for
   * @param changes the loadout and the ops, no dry run
   * @return the counts and the detail of every op that was not applied
   * @throws NotFoundException when the member no longer has the loadout
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto applyConfirmed(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutNotesChange changes) {
    return runner.run(caller, this, changes, false);
  }

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.LOADOUT_NOTE;
  }

  @Override
  public boolean dryRun(@NotNull ExchangeLoadoutNotesChange changes) {
    return changes.dryRun();
  }

  @Override
  public @Nullable String opId(@NotNull ExchangeLoadoutNotesChange changes, int index) {
    return changes.ops().get(index).opId();
  }

  /**
   * Takes the member's loaner locks, as every write of a ship does first, so two sets of notes
   * count and check one after the other, then checks that the ops are complete and the loadout is
   * the member's (REQ-LXCH-007).
   *
   * @param caller the client, installation and member
   * @param changes the loadout and the ops
   * @return one write per op
   * @throws NotFoundException for an unknown loadout and another member's
   * @throws BadRequestException when an op lacks a field its kind needs
   */
  @Override
  public @NotNull List<Planned<NoteWrite>> plan(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutNotesChange changes) {
    if (!changes.ops().stream().allMatch(Op::complete)) {
      throw new BadRequestException("A note op lacks a field its kind needs");
    }
    shipCommands.lockLoaners(caller.member());
    LoadoutState loadout =
        states.of(caller.member(), List.of(changes.loadoutId())).get(changes.loadoutId());
    if (loadout == null) {
      throw new NotFoundException("The loadout is unknown to the member.");
    }
    return changes.ops().stream()
        .map(op -> new NoteWrite(loadout.id(), loadout.name(), op))
        .map(ExchangeChangeSetAdapter::write)
        .toList();
  }

  /**
   * Counts the stored notes the set names for a delete against all of the member's notes, whatever
   * the counter of the delete; a changed text is no removal (REQ-LXCH-008).
   *
   * @param caller the client, installation and member
   * @param changes the loadout and the ops
   * @param plan the plan
   * @return {@code true} when the member must confirm the set
   */
  @Override
  public boolean holdsBack(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoadoutNotesChange changes,
      @NotNull List<Planned<NoteWrite>> plan) {
    if (changes.ops().stream().noneMatch(Op::deletes)) {
      return false;
    }
    Set<UUID> named =
        changes.ops().stream()
            .filter(Op::deletes)
            .map(Op::noteId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    long removals =
        notes.view(caller.member(), changes.loadoutId()).notes().stream()
            .map(LoadoutNoteDto::id)
            .filter(named::contains)
            .count();
    return guard.requiresConfirmation(
        caller, ExchangeResource.LOADOUT_NOTE, loadouts.countNotes(caller.member()), removals);
  }

  @Override
  public @NotNull Execution<NoteWrite> start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batchId,
      @NotNull List<Planned<NoteWrite>> plan,
      boolean dryRun) {
    return new ExchangeLoadoutNoteRun(caller, batchId, dryRun, batch, journal, liveSync);
  }
}
