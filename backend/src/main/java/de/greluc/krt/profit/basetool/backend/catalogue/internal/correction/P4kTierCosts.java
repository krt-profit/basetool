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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells what a correction does to the costs of a blueprint's tier, which the import stores whole or
 * not at all (REQ-P4K-003, REQ-P4K-092).
 */
final class P4kTierCosts {

  private static final String TIERS = "tiers";

  /** Non-instantiable holder of static helpers. */
  private P4kTierCosts() {}

  /**
   * Whether a correction removes a whole tier, which moves the tiers behind it.
   *
   * @param correction the correction
   * @return {@code true} for the removal of an entry of the tier list
   */
  static boolean removesTier(@NotNull P4kPlannedCorrection correction) {
    return correction.removal() && correction.path().place().equals(TIERS);
  }

  /**
   * Whether the first tier of a record gives a recipe.
   *
   * @param record the record with every correction
   * @return {@code false} without a tier and for one whose costs the import cannot store
   */
  static boolean firstGivesRecipe(@NotNull Record record) {
    return record instanceof P4kBlueprintDto blueprint
        && blueprint.tiers() != null
        && !blueprint.tiers().isEmpty()
        && blueprint.tiers().getFirst() != null
        && blueprint.tiers().getFirst().givesRecipe();
  }

  /**
   * Whether the import can store what corrections change in the tier one of them reaches.
   *
   * @param raw the record as the catalogue lists it
   * @param record a corrected record that still holds every tier
   * @param correction the correction
   * @return {@code false} when the tier gives no recipe, holds a gap the catalogue's does not
   *     ({@link P4kTierGaps}) or has another craft time, which nothing reads inside a tier; {@code
   *     true} for a correction outside the tiers and for the removal of one
   */
  static boolean storable(
      @NotNull Record raw, @NotNull Record record, @NotNull P4kPlannedCorrection correction) {
    List<P4kCorrectionPath.Segment> segments = correction.path().segments();
    if (!(record instanceof P4kBlueprintDto)
        || !segments.getFirst().component().equals(TIERS)
        || removesTier(correction)) {
      return true;
    }
    P4kCorrectionPath path = new P4kCorrectionPath(segments.subList(0, 1));
    Integer index = segments.size() == 1 ? correction.index() : null;
    P4kBlueprintDto.Tier tier = tier(record, path, index);
    P4kBlueprintDto.Tier rawTier = tier(raw, path, index);
    return tier != null
        && tier.givesRecipe()
        && rawTier != null
        && Objects.equals(tier.craftTimeSeconds().value(), rawTier.craftTimeSeconds().value())
        && P4kTierGaps.of(rawTier).containsAll(P4kTierGaps.of(tier));
  }

  @Nullable
  private static P4kBlueprintDto.Tier tier(
      @NotNull Record record, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    P4kRecordPaths.Located located = P4kRecordPaths.read(record, path, index);
    return located != null && located.value() instanceof P4kBlueprintDto.Tier tier ? tier : null;
  }
}
