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

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopied;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSeen;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotsRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import java.util.Arrays;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The one way into every write of a loadout; each part of the loadout has its own service. */
@Service
@RequiredArgsConstructor
@Transactional
class LoadoutCommandService implements LoadoutCommands {

  private final LoadoutService loadouts;
  private final LoadoutDraftService drafts;
  private final LoadoutEquipmentService equipment;
  private final LoadoutMoveService moves;
  private final ActiveLoadoutService activeLoadouts;
  private final LoadoutLiveSync liveSync;

  @Override
  public @NotNull LoadoutDto create(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCreateRequest request) {
    LoadoutLimitChecks.requireName(request.name());
    LoadoutLimitChecks.requireLink(request.erkulUrl());
    return announced(userId, loadouts.create(userId, shipId, request));
  }

  @Override
  public @NotNull LoadoutDto createFilled(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutDraft draft) {
    LoadoutLimitChecks.requireName(draft.label().name());
    LoadoutLimitChecks.requireLink(draft.label().erkulUrl());
    LoadoutLimitChecks.requireSettings(draft.entries(), draft.assignments());
    return announced(userId, drafts.create(userId, shipId, draft));
  }

  @Override
  public @NotNull LoadoutCopied copy(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutCopyRequest request,
      @NotNull NotesAccess access) {
    LoadoutLimitChecks.requireName(request.name());
    return announced(userId, loadouts.copy(userId, loadoutId, request, access));
  }

  @Override
  public @NotNull LoadoutDto changeLabel(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutLabelRequest request) {
    LoadoutLimitChecks.requireVersion(request.labelVersion());
    LoadoutLimitChecks.requireName(request.name());
    LoadoutLimitChecks.requireLink(request.erkulUrl());
    return announced(userId, loadouts.changeLabel(userId, loadoutId, request));
  }

  @Override
  public @NotNull LoadoutEquipmentDto saveEquipment(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutEquipmentRequest request) {
    LoadoutLimitChecks.requireVersion(request.equipmentVersion());
    LoadoutLimitChecks.requireSettings(request.entries(), request.assignments());
    return announced(userId, equipment.save(userId, loadoutId, request));
  }

  @Override
  public @NotNull LoadoutMoveDto moveEntry(
      @NotNull UUID userId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutMoveRequest request,
      @NotNull NotesAccess access) {
    LoadoutLimitChecks.requireVersion(request.equipmentVersion());
    LoadoutLimitChecks.requireSlots(Arrays.asList(request.from(), request.to()));
    return announced(userId, moves.move(userId, loadoutId, request, access));
  }

  @Override
  public @NotNull ActiveLoadoutDto changeActive(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull ActiveLoadoutRequest request) {
    LoadoutLimitChecks.requireVersion(request.activeVersion());
    return announced(userId, activeLoadouts.change(userId, shipId, request));
  }

  @Override
  public @NotNull LoadoutEquipmentDto changeSlots(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutSlotsRequest request) {
    LoadoutLimitChecks.requireVersion(request.equipmentVersion());
    LoadoutLimitChecks.requireSettings(request.entries(), request.assignments());
    LoadoutLimitChecks.requireSlots(request.resetEntries());
    LoadoutLimitChecks.requireSlots(request.resetAssignments());
    return announced(userId, equipment.change(userId, loadoutId, request));
  }

  @Override
  public void deleteUnchanged(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutSeen seen) {
    LoadoutLimitChecks.requireVersion(seen.labelVersion());
    LoadoutLimitChecks.requireVersion(seen.equipmentVersion());
    loadouts.delete(userId, loadoutId, seen);
    liveSync.hangarChanged(userId);
  }

  @Override
  public void delete(@NotNull UUID userId, @NotNull UUID loadoutId) {
    loadouts.delete(userId, loadoutId, null);
    liveSync.hangarChanged(userId);
  }

  private <T> @NotNull T announced(@NotNull UUID userId, @NotNull T written) {
    liveSync.hangarChanged(userId);
    return written;
  }
}
