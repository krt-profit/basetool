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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPatchReset;
import de.greluc.krt.profit.basetool.backend.patchchange.api.WipeGroup;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Takes the loaner locks of every member whose ships the ship wipe removes or whose active loadouts
 * the reset clears, together and before the first ship (REQ-PATCH-065). It counts and changes
 * nothing itself.
 */
@Component
@Order(PatchEffectOrder.MEMBER_LOCKS)
@RequiredArgsConstructor
class MemberLockEffect implements PatchEffect {

  private final ShipPatchWipe ships;
  private final LoadoutPatchReset loadouts;

  @Override
  public @NotNull PatchCounts preview(@NotNull PatchChangePlan plan) {
    return PatchCounts.none();
  }

  @Override
  public @NotNull PatchCounts apply(@NotNull PatchChangeRun run) {
    PatchChangeOptions options = run.plan().options();
    Instant liveAt = run.plan().liveAt();
    Set<UUID> members = new HashSet<>();
    if (options.wipeGroups().contains(WipeGroup.IN_GAME_SHIPS)) {
      members.addAll(ships.ownersToWipe(liveAt));
    }
    if (options.resetActiveLoadouts()) {
      members.addAll(loadouts.membersToReset(liveAt));
    }
    if (!members.isEmpty()) {
      ships.lockMembers(members);
    }
    return PatchCounts.none();
  }
}
