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

import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Outcome.APPLIED;
import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Outcome.UNCHANGED;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Effects;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Execution;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Outcome;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt.Stored;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSeen;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotsRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides and writes the ops of one loadout change set in order, with every ship it touches locked
 * (REQ-LXCH-006). A refused op leaves the others in place.
 */
final class ExchangeLoadoutRun implements Execution<Op> {

  private final ExchangeLoadoutRuns with;
  private final ExchangeCaller caller;
  private final UUID batchId;
  private final boolean dryRun;

  private final ExchangeLoadoutRefusals refusals;

  /** The loadouts the set names, as the earlier ops left them. */
  private final Map<UUID, LoadoutState> loadouts;

  /**
   * Prepares a run.
   *
   * @param with the collaborators
   * @param caller the client, installation and member
   * @param batchId the change set's id in the journal
   * @param dryRun whether the caller rolls everything back, so nothing is journaled
   * @param ships the member's ships the set touches, locked, each with whether it is a loaner
   * @param loadouts the member's loadouts the set names
   */
  ExchangeLoadoutRun(
      @NotNull ExchangeLoadoutRuns with,
      @NotNull ExchangeCaller caller,
      @NotNull UUID batchId,
      boolean dryRun,
      @NotNull Map<UUID, Boolean> ships,
      @NotNull Map<UUID, LoadoutState> loadouts) {
    this.with = with;
    this.caller = caller;
    this.batchId = batchId;
    this.dryRun = dryRun;
    this.refusals = new ExchangeLoadoutRefusals(with, caller, ships);
    this.loadouts = new HashMap<>(loadouts);
  }

  @Override
  public @NotNull Outcome run(@NotNull Op op) {
    return switch (op.kind()) {
      case LINK -> link(op);
      case CREATE -> create(op);
      case UPDATE -> update(op);
      case SLOTS -> slots(op);
      case ACTIVATE -> activate(op);
      case DELETE -> delete(op);
    };
  }

  @Override
  public @NotNull Effects effects() {
    return Effects.NONE;
  }

  @Override
  public void announce() {
    with.liveSync.loadoutsChanged(caller.member());
  }

  private @NotNull Outcome link(@NotNull Op op) {
    LoadoutState loadout = named(op);
    if (loadout == null) {
      return ExchangeLoadoutRefusals.UNMATCHED;
    }
    String externalId = Objects.requireNonNull(op.externalId());
    String linked = with.links.externalOf(caller, loadout.id());
    if (linked != null) {
      return linked.equals(externalId)
          ? UNCHANGED
          : Outcome.rejected(ExchangeReasons.LINK_TARGET_TAKEN);
    }
    with.links.attach(caller, externalId, loadout.id());
    record(
        ExchangeJournalAction.LOADOUT_LINK,
        loadout.id().toString(),
        null,
        new ExchangeLoadoutJournal.Link(externalId, loadout.name()));
    return APPLIED;
  }

  private @NotNull Outcome create(@NotNull Op op) {
    Outcome refusal = refusals.ofShip(op);
    if (refusal == null) {
      refusal = refusals.ofFormer(op, named(op) != null);
    }
    if (refusal != null) {
      return refusal;
    }
    String externalId = Objects.requireNonNull(op.externalId());
    if (with.links.loadoutOf(caller, externalId) != null) {
      return Outcome.versionConflict(null);
    }
    UUID shipId = ExchangeLoadoutRefusals.shipId(op);
    LoadoutCreateRequest label =
        new LoadoutCreateRequest(
            Objects.requireNonNullElse(op.name(), ""),
            op.erkulUrl() == null ? null : op.erkulUrl().erkulUrl());
    LoadoutDraft draft =
        new LoadoutDraft(
            label, op.paint() == null ? null : op.paint().itemBt(), entries(op), assignments(op));
    LoadoutAttempt<LoadoutDto> attempt =
        with.batch.attempt(commands -> commands.createFilled(caller.member(), shipId, draft));
    if (!(attempt instanceof Stored<LoadoutDto>(LoadoutDto created))) {
      return refusals.ofAttempt(attempt, null, shipId, label.name());
    }
    UUID id = Objects.requireNonNull(created).id();
    with.links.attach(caller, externalId, id);
    refresh(List.of(id));
    record(ExchangeJournalAction.LOADOUT_CREATE, id.toString(), null, loadouts.get(id));
    return APPLIED;
  }

  private @NotNull Outcome update(@NotNull Op op) {
    LoadoutState before = named(op);
    if (before == null) {
      return ExchangeLoadoutRefusals.UNMATCHED;
    }
    long seen = Objects.requireNonNull(op.version());
    LoadoutLabelRequest label =
        new LoadoutLabelRequest(
            Objects.requireNonNullElse(op.name(), before.name()),
            op.erkulUrl() == null ? before.erkulUrl() : op.erkulUrl().erkulUrl(),
            seen);
    LoadoutAttempt<LoadoutDto> attempt =
        with.batch.attempt(commands -> commands.changeLabel(caller.member(), before.id(), label));
    if (!(attempt instanceof Stored<LoadoutDto>(LoadoutDto after))) {
      return refusals.ofAttempt(attempt, before.id(), before.shipId(), label.name());
    }
    return changed(
        ExchangeJournalAction.LOADOUT_UPDATE,
        before,
        Objects.requireNonNull(after).labelVersion() == seen);
  }

  private @NotNull Outcome slots(@NotNull Op op) {
    LoadoutState before = named(op);
    if (before == null) {
      return ExchangeLoadoutRefusals.UNMATCHED;
    }
    long seen = Objects.requireNonNull(op.slotsVersion());
    LoadoutSlotsRequest request =
        new LoadoutSlotsRequest(
            seen,
            entries(op),
            op.resetSlots(),
            assignments(op),
            op.resetAssignments(),
            op.paint() == null ? null : new LoadoutPaintRequest(op.paint().itemBt()));
    LoadoutAttempt<LoadoutEquipmentDto> attempt =
        with.batch.attempt(commands -> commands.changeSlots(caller.member(), before.id(), request));
    if (!(attempt instanceof Stored<LoadoutEquipmentDto>(LoadoutEquipmentDto after))) {
      return refusals.ofAttempt(attempt, before.id(), before.shipId(), before.name());
    }
    return changed(
        ExchangeJournalAction.LOADOUT_SLOTS,
        before,
        Objects.requireNonNull(after).equipmentVersion() == seen);
  }

  private @NotNull Outcome activate(@NotNull Op op) {
    Outcome refusal = refusals.ofShip(op);
    if (refusal != null) {
      return refusal;
    }
    LoadoutState wanted = named(op);
    if (wanted == null && op.loadoutId() != null) {
      return ExchangeLoadoutRefusals.UNMATCHED;
    }
    UUID shipId = ExchangeLoadoutRefusals.shipId(op);
    UUID wantedId = wanted == null ? null : wanted.id();
    long seen = Objects.requireNonNull(op.activeVersion());
    final ActiveLoadoutDto before = with.states.activeOf(caller.member(), shipId);
    LoadoutAttempt<ActiveLoadoutDto> attempt =
        with.batch.attempt(commands ->
            commands.changeActive(
                caller.member(), shipId, new ActiveLoadoutRequest(wantedId, seen)));
    if (!(attempt instanceof Stored<ActiveLoadoutDto>(ActiveLoadoutDto after))) {
      return refusals.ofAttempt(attempt, wantedId, shipId, "");
    }
    if (Objects.requireNonNull(after).activeVersion() == seen) {
      return UNCHANGED;
    }
    record(
        ExchangeJournalAction.LOADOUT_ACTIVATE,
        ExchangeLoadoutJournal.markKey(shipId),
        ExchangeLoadoutJournal.Mark.of(before),
        ExchangeLoadoutJournal.Mark.of(after));
    refresh(
        loadouts.values().stream()
            .filter(loadout -> loadout.shipId().equals(shipId))
            .map(LoadoutState::id)
            .toList());
    return APPLIED;
  }

  private @NotNull Outcome delete(@NotNull Op op) {
    LoadoutState before = named(op);
    if (before == null) {
      return refusals.isKnown(op) ? UNCHANGED : ExchangeLoadoutRefusals.UNMATCHED;
    }
    LoadoutSeen seen =
        new LoadoutSeen(
            Objects.requireNonNull(op.version()), Objects.requireNonNull(op.slotsVersion()));
    LoadoutAttempt<LoadoutState> attempt =
        with.batch.attempt(commands -> {
          commands.deleteUnchanged(caller.member(), before.id(), seen);
          return before;
        });
    if (!(attempt instanceof Stored<LoadoutState>)) {
      return refusals.ofAttempt(attempt, before.id(), before.shipId(), before.name());
    }
    loadouts.remove(before.id());
    record(ExchangeJournalAction.LOADOUT_DELETE, before.id().toString(), before, null);
    return APPLIED;
  }

  /**
   * Closes a write of a stored loadout.
   *
   * @param action what the write did
   * @param before the loadout before it
   * @param same whether the write found the state it asked for
   * @return the outcome
   */
  private @NotNull Outcome changed(
      @NotNull ExchangeJournalAction action, @NotNull LoadoutState before, boolean same) {
    if (same) {
      return UNCHANGED;
    }
    refresh(List.of(before.id()));
    record(action, before.id().toString(), before, loadouts.get(before.id()));
    return APPLIED;
  }

  private void refresh(@NotNull Collection<UUID> ids) {
    ids.forEach(loadouts::remove);
    loadouts.putAll(with.states.of(caller.member(), ids));
  }

  private void record(
      @NotNull ExchangeJournalAction action,
      @NotNull String key,
      @Nullable Object before,
      @Nullable Object after) {
    if (!dryRun) {
      with.journal.record(
          caller,
          batchId,
          action,
          key,
          action == ExchangeJournalAction.LOADOUT_DELETE,
          before,
          after);
    }
  }

  private @Nullable LoadoutState named(@NotNull Op op) {
    return loadouts.get(ExchangeIds.parse(op.loadoutId()));
  }

  private static @NotNull List<SlotEntryRequest> entries(@NotNull Op op) {
    return op.slots().stream().map(ExchangeLoadoutRun::entry).toList();
  }

  private static @NotNull SlotEntryRequest entry(@NotNull ExchangeLoadoutChangeSet.Slot slot) {
    return new SlotEntryRequest(
        slot.slot(),
        slot.itemBt(),
        slot.acquisition(),
        slot.blueprintGuid(),
        slot.qualities() == null
            ? null
            : slot.qualities().stream()
                .map(quality -> new PartQualityDto(quality.position(), quality.quality()))
                .toList());
  }

  private static @NotNull List<SlotAssignmentDto> assignments(@NotNull Op op) {
    return op.assignments().stream()
        .map(set -> new SlotAssignmentDto(set.slot(), set.assignment()))
        .toList();
  }
}
