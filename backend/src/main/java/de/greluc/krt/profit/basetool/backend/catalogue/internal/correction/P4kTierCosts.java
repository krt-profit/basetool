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
import org.jetbrains.annotations.NotNull;

/**
 * Tells what a correction does to the costs of a blueprint's tier, which the import stores whole or
 * not at all (REQ-P4K-003, REQ-P4K-092).
 */
final class P4kTierCosts {

  private static final String TIERS = "tiers";
  private static final String CRAFT_TIME = "craftTimeSeconds";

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
   * Whether the import can store the costs of the tier a correction reaches.
   *
   * @param record a corrected record that still holds every tier
   * @param correction the correction
   * @return {@code false} when the tier has no mandatory cost or leaves a value of one unread;
   *     {@code true} for a correction of anything but a tier's costs
   */
  static boolean storable(@NotNull Record record, @NotNull P4kPlannedCorrection correction) {
    List<P4kCorrectionPath.Segment> segments = correction.path().segments();
    if (!(record instanceof P4kBlueprintDto)
        || !segments.getFirst().component().equals(TIERS)
        || removesTier(correction)
        || correction.path().place().equals(TIERS + "." + CRAFT_TIME)) {
      return true;
    }
    P4kRecordPaths.Located tier =
        P4kRecordPaths.read(
            record,
            new P4kCorrectionPath(segments.subList(0, 1)),
            segments.size() == 1 ? correction.index() : null);
    return tier != null
        && tier.value() instanceof P4kBlueprintDto.Tier costs
        && costs.mandatory() != null
        && costs.whole();
  }
}
