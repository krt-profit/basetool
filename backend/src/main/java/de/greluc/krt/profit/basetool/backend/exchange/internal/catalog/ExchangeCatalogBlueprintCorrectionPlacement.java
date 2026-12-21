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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K blueprint record in one variant of its row (REQ-CATX-015): the craft
 * time, the default availability, the category and the produced item at their fields, a value of
 * the first tier's recipe at {@code /recipe}. Any other path, a game text among them, is not
 * placed.
 *
 * @param blueprint the blueprint
 * @param publicOnly whether a value is delivered only when attested as unencrypted
 */
record ExchangeCatalogBlueprintCorrectionPlacement(
    @NotNull CatalogueBlueprintFacts blueprint, boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** The row field of each placed p4kx path, with the value that decides whether it is public. */
  private static final Map<String, Field> FIELDS =
      Map.of(
          "craftTimeSeconds",
          new Field("/craftTimeSeconds", CatalogueBlueprintFacts::craftTimeSeconds),
          "defaultAvailable",
          new Field("/availableByDefault", CatalogueBlueprintFacts::availableByDefault),
          "categoryGuid",
          new Field("/categoryGuid", CatalogueBlueprintFacts::categoryId),
          "producedItemGuid",
          new Field("/itemGuid", CatalogueBlueprintFacts::itemGuid));

  /** The export path prefixes of the first tier's costs, which the row's recipe holds. */
  private static final List<String> RECIPE_PATHS =
      List.of("tiers[0].mandatory", "tiers[0].optional");

  /** The JSON Pointer of the recipe. */
  private static final String RECIPE = "/recipe";

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    if (RECIPE_PATHS.stream().anyMatch(correction.exportPath()::startsWith)) {
      CatalogueAttested<?> recipe = blueprint.recipe();
      return recipe.value() != null && (!publicOnly || recipe.unencrypted()) ? RECIPE : null;
    }
    Field field = FIELDS.get(correction.exportPath());
    if (field == null || correction.index() != null) {
      return null;
    }
    return !publicOnly || field.value().apply(blueprint).unencrypted() ? field.pointer() : null;
  }

  /**
   * A row field a correction can mark.
   *
   * @param pointer the field's JSON Pointer
   * @param value the stored value that decides whether the public variant delivers the field
   */
  private record Field(
      @NotNull String pointer,
      @NotNull Function<CatalogueBlueprintFacts, CatalogueAttested<?>> value) {}
}
