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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K commodity record in one variant of its row (REQ-CATX-015): the
 * density, the {@code ResourceType}, the refining target and the resource group, which is the first
 * entry of the delivered group path. Any other path, a game text among them, is not placed.
 *
 * @param commodity the commodity
 * @param publicOnly whether a value is delivered only when attested as unencrypted
 * @param groupsDelivered how many resource groups the row delivers
 */
record ExchangeCatalogCommodityCorrectionPlacement(
    @NotNull CatalogueCommodityFacts commodity, boolean publicOnly, int groupsDelivered)
    implements ExchangeCatalogCorrections.Placement {

  /** The p4kx path of the commodity's resource group. */
  private static final String GROUP_PATH = "typeGuid";

  /** Where the row delivers its resource group. */
  private static final String GROUP_POINTER = "/resourceGroups/0";

  /** The row field of each placed p4kx path, with the value that decides whether it is public. */
  private static final Map<String, Field> FIELDS =
      Map.of(
          "densityGramsPerCubicCentimetre",
          new Field("/density", CatalogueCommodityFacts::density),
          "subtypeGuid",
          new Field("/resourceTypeGuid", CatalogueCommodityFacts::resourceTypeGuid),
          "refinedSubtypeGuid",
          new Field("/refinedCommodityGuid", CatalogueCommodityFacts::refinedCommodityId));

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    if (correction.index() != null) {
      return null;
    }
    String path = correction.exportPath();
    if (GROUP_PATH.equals(path)) {
      return groupsDelivered > 0 ? GROUP_POINTER : null;
    }
    Field field = FIELDS.get(path);
    if (field == null) {
      return null;
    }
    return !publicOnly || field.value().apply(commodity).unencrypted() ? field.pointer() : null;
  }

  /**
   * A row field a correction can mark.
   *
   * @param pointer the field's JSON Pointer
   * @param value the stored value that decides whether the public variant delivers the field
   */
  private record Field(
      @NotNull String pointer,
      @NotNull Function<CatalogueCommodityFacts, CatalogueAttested<?>> value) {}
}
