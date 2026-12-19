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

import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationPatchReset;
import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationResetCount;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The reputation effect of a patch change (REQ-PATCH-019): when its option is on, every faction
 * standing stored before the live time is cleared.
 */
@Component
@Order(PatchEffectOrder.REPUTATION)
@RequiredArgsConstructor
class ReputationResetEffect implements PatchEffect {

  private final ReputationPatchReset reputation;

  @Override
  public @NotNull PatchCounts preview(@NotNull PatchChangePlan plan) {
    if (!plan.options().resetReputation()) {
      return PatchCounts.none();
    }
    return counts(reputation.countResettable(plan.liveAt()));
  }

  @Override
  public @NotNull PatchCounts apply(@NotNull PatchChangeRun run) {
    if (!run.plan().options().resetReputation()) {
      return PatchCounts.none();
    }
    return counts(reputation.reset(run.plan().liveAt(), run.patchChangeId(), run.label()));
  }

  /**
   * Turns the reputation module's count into the patch change's two count kinds.
   *
   * @param reset the standings and members counted or cleared
   * @return the counts
   */
  private static @NotNull PatchCounts counts(@NotNull ReputationResetCount reset) {
    return PatchCounts.of(PatchCount.REPUTATION_STANDINGS_CLEARED, reset.standings())
        .plus(PatchCounts.of(PatchCount.REPUTATION_MEMBERS_AFFECTED, reset.members()));
  }
}
