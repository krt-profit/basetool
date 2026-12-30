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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintCategory;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Curated starter products for the one-time seed and catalogue-independent filtering. */
public final class DefaultBlueprintCatalog {

  private static final Map<String, BlueprintCategory> STARTERS =
      Map.of(
          "S-38 Magazine (20 cap)", BlueprintCategory.MAGAZINES,
          "P4-AR Magazine (40 cap)", BlueprintCategory.MAGAZINES,
          "Field Recon Suit Arms", BlueprintCategory.ARMOR,
          "Field Recon Suit Core", BlueprintCategory.ARMOR,
          "Field Recon Suit Helmet", BlueprintCategory.ARMOR,
          "Field Recon Suit Legs", BlueprintCategory.ARMOR,
          "S-38 Pistol", BlueprintCategory.WEAPONS,
          "P4-AR Rifle", BlueprintCategory.WEAPONS);

  /** Starter display names in the external blueprint manager's spelling (REQ-INV-017). */
  static final Set<String> STARTER_PRODUCT_NAMES = STARTERS.keySet();

  private DefaultBlueprintCatalog() {}

  /**
   * Supplies a curated category only for an unclassified starter product.
   *
   * @param productName exact display name
   * @param category category derived from the catalogue
   * @return the effective filter category
   */
  static @NotNull BlueprintCategory categoryFor(
      @Nullable String productName, @NotNull BlueprintCategory category) {
    return category == BlueprintCategory.OTHER && productName != null
        ? STARTERS.getOrDefault(productName, category)
        : category;
  }
}
