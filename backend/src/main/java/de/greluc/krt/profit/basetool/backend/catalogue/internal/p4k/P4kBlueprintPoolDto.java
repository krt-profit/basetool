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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A blueprint pool of the catalogue ({@code definitions.blueprintPools}): the blueprints a contract
 * reward draws from, with the total weight and the contracts that draw from it (REQ-P4K-106).
 *
 * @param guid the Record GUID
 * @param className the Record name, e.g. {@code BP_MISSIONREWARD_RDC_Generic}
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param slots the slots in the catalogue's order, duplicates and slots without a blueprint kept;
 *     {@code null} when the catalogue states no list
 * @param totalWeight the sum of the slot weights as {@code projections.blueprintPoolWeights} states
 *     it
 * @param rewardSources the contracts that draw from the pool, in the catalogue's order
 */
public record P4kBlueprintPoolDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable List<P4kBlueprintPoolSlot> slots,
    @NotNull P4kSourced<Double> totalWeight,
    @NotNull List<P4kBlueprintRewardSource> rewardSources)
    implements P4kRecord {

  /**
   * Copies the lists.
   *
   * @param guid the Record GUID
   * @param className the Record name
   * @param recordPath the record path
   * @param identityOrigin the identity's origin
   * @param slots the slots, or {@code null}
   * @param totalWeight the total weight
   * @param rewardSources the reward sources
   */
  public P4kBlueprintPoolDto {
    slots = slots == null ? null : List.copyOf(slots);
    rewardSources = List.copyOf(rewardSources);
  }

  /**
   * Returns no name: a pool has none.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }
}
