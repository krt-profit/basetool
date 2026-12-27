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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import org.jetbrains.annotations.NotNull;

/** What changes on a material UEX adopts by name. */
final class UexMaterialAdoption {

  private UexMaterialAdoption() {}

  /**
   * Flips a {@link MaterialSourceSystem#WIKI_ONLY} material that UEX just adopted by name to {@link
   * MaterialSourceSystem#BOTH}, making it visible in trading flows; any other row is left
   * unchanged.
   *
   * @param material the locally-resolved material UEX just linked by name
   */
  static void promote(@NotNull Material material) {
    if (material.getSourceSystems() == MaterialSourceSystem.WIKI_ONLY) {
      material.setSourceSystems(MaterialSourceSystem.BOTH);
      material.setIsVisible(true);
    }
  }
}
