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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The verdict of one item against one loadout port (REQ-P4K-103).
 *
 * @param verdict the worst verdict among the reasons, {@code FITS} without any
 * @param reasons every reason that holds, in declaration order
 */
public record LoadoutFit(
    @NotNull LoadoutFitVerdict verdict, @NotNull @Unmodifiable List<LoadoutFitReason> reasons) {

  /** The verdict without a reason against the item, the one of a port's factory occupant. */
  public static final LoadoutFit FITS = new LoadoutFit(LoadoutFitVerdict.FITS, List.of());

  /**
   * Copies the reasons.
   *
   * @param verdict the verdict
   * @param reasons the reasons
   */
  public LoadoutFit {
    reasons = List.copyOf(reasons);
  }

  /**
   * Builds the verdict of some reasons.
   *
   * @param reasons the reasons that hold
   * @return the worst verdict among them with the reasons in declaration order
   */
  @NotNull
  public static LoadoutFit of(@NotNull Set<LoadoutFitReason> reasons) {
    LoadoutFitVerdict verdict =
        reasons.stream()
            .map(LoadoutFitReason::getVerdict)
            .max(Enum::compareTo)
            .orElse(LoadoutFitVerdict.FITS);
    return new LoadoutFit(verdict, reasons.stream().sorted().toList());
  }
}
