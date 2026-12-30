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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintPoolFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of a P4K blueprint pool record in one variant of its row (REQ-CATX-015): a
 * slot's weight or blueprint at the row's entry for that slot, the total weight at its field.
 *
 * @param pool the pool
 * @param delivered the slot indices the row delivers, in row order
 * @param publicOnly whether the total weight is delivered only when attested as unencrypted
 */
record ExchangeCatalogBlueprintPoolPlacement(
    @NotNull CatalogueBlueprintPoolFacts pool,
    @NotNull @Unmodifiable List<Integer> delivered,
    boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** A slot's field: group 1 the slot index, group 2 the field. */
  private static final Pattern SLOT =
      Pattern.compile("slots\\[(\\d{1,9})]\\.(weight|blueprintGuid)");

  /** The p4kx path of the pool's total weight. */
  private static final String TOTAL_WEIGHT = "totalWeight";

  /**
   * Copies the delivered slot indices.
   *
   * @param pool the pool
   * @param delivered the delivered slot indices
   * @param publicOnly whether the row is of the public variant
   */
  ExchangeCatalogBlueprintPoolPlacement {
    delivered = List.copyOf(delivered);
  }

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    if (correction.index() != null) {
      return null;
    }
    String path = correction.placementPath();
    if (TOTAL_WEIGHT.equals(path)) {
      return !publicOnly || pool.totalWeight().unencrypted() ? "/totalWeight" : null;
    }
    Matcher slot = SLOT.matcher(path);
    if (!slot.matches()) {
      return null;
    }
    int position = delivered.indexOf(Integer.parseInt(slot.group(1)));
    return position < 0 ? null : "/slots/" + position + "/" + slot.group(2);
  }
}
