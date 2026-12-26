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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutResetCount;
import de.greluc.krt.profit.basetool.backend.patchchange.api.WipeGroup;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The loadout effect of a patch change (REQ-LOADOUT-023): when its option is on, every active mark
 * set before the live time is cleared. It reads the members again, since one of them can have got
 * such a mark back after {@link MemberLockEffect} took the locks.
 */
@Component
@Order(PatchEffectOrder.LOADOUTS)
@RequiredArgsConstructor
class LoadoutResetEffect implements PatchEffect {

  private final LoadoutPatchReset loadouts;
  private final ShipPatchWipe ships;

  @Override
  public @NotNull PatchCounts preview(@NotNull PatchChangePlan plan) {
    PatchChangeOptions options = plan.options();
    if (!options.resetActiveLoadouts()) {
      return PatchCounts.none();
    }
    Set<UUID> endingShips =
        options.wipeGroups().contains(WipeGroup.IN_GAME_SHIPS)
            ? ships.endingWithWipe(plan.liveAt())
            : Set.of();
    return counts(loadouts.countResettable(plan.liveAt(), endingShips));
  }

  @Override
  public @NotNull PatchCounts apply(@NotNull PatchChangeRun run) {
    if (!run.plan().options().resetActiveLoadouts()) {
      return PatchCounts.none();
    }
    Instant liveAt = run.plan().liveAt();
    Set<UUID> members = loadouts.membersToReset(liveAt);
    if (!members.isEmpty()) {
      ships.lockFurtherMembers(members);
    }
    return counts(loadouts.reset(liveAt, run.patchChangeId(), run.label()));
  }

  /**
   * Turns the loadout module's count into the patch change's two count kinds.
   *
   * @param reset the ships and members counted or cleared
   * @return the counts
   */
  private static @NotNull PatchCounts counts(@NotNull LoadoutResetCount reset) {
    return PatchCounts.of(PatchCount.ACTIVE_LOADOUTS_CLEARED, reset.ships())
        .plus(PatchCounts.of(PatchCount.ACTIVE_LOADOUT_MEMBERS_AFFECTED, reset.members()));
  }
}
