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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A member's entry on a slot of the current Build, with the verdict of the fit rule
 * (REQ-LOADOUT-005, REQ-LOADOUT-016).
 *
 * @param entry the entry
 * @param retired whether its part is one a new reference may not take, the factory part apart
 * @param fit whether the slot takes the part, or may be left empty
 */
record JudgedEntry(@NotNull SlotEntry entry, boolean retired, @NotNull LoadoutFit fit) {

  /**
   * Tells whether the entry no longer holds, so the factory part counts in its place.
   *
   * @return {@code true} when its part is retired or does not fit
   */
  boolean stale() {
    return retired || fit.verdict() == LoadoutFitVerdict.DOES_NOT_FIT;
  }

  /**
   * Tells why the factory part counts in the entry's place.
   *
   * @return the reason, or {@code null} for an entry that holds
   */
  @Nullable
  StandInReason standIn() {
    if (retired) {
      return StandInReason.PART_RETIRED;
    }
    return stale() ? StandInReason.PART_DOES_NOT_FIT : null;
  }
}
