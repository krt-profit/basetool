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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDismantleProcessDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values the P4K leads on one blueprint (REQ-P4K-027).
 *
 * @param producedItem the item the run links the blueprint to, or {@code null}
 * @param producedItemOrigin the origin of that link
 * @param producedItemGuid the produced item's GUID, or {@code null}
 * @param outputName the produced item's name the run leads, or {@code null}
 * @param category the blueprint category the run resolved, or {@code null}
 * @param craftTimeSeconds the first tier's craft time, or {@code null}
 * @param defaultAvailable whether a player has the blueprint by default, or {@code null}
 * @param dismantle the dismantle process, or {@code null}
 * @param recipe the first tier's recipe, or {@code null} without a tier
 * @param recipeOrigin the origin of {@code recipe}
 * @param returns the dismantle returns, or {@code null} without a dismantle
 * @param returnsOrigin the origin of {@code returns}
 */
record P4kBlueprintValues(
    @Nullable GameItem producedItem,
    @NotNull P4kValueOrigin producedItemOrigin,
    @Nullable UUID producedItemGuid,
    @Nullable String outputName,
    @Nullable BlueprintCategory category,
    @Nullable Integer craftTimeSeconds,
    @Nullable Boolean defaultAvailable,
    @Nullable P4kDismantleProcessDto dismantle,
    @Nullable P4kBlueprintRecipe recipe,
    @NotNull P4kValueOrigin recipeOrigin,
    @Nullable List<P4kBlueprintRecipe.Return> returns,
    @NotNull P4kValueOrigin returnsOrigin) {

  /**
   * The recipe: the requirement groups, their modifiers and lines and the recipe-wide modifiers.
   */
  static final String RECIPE = "requirement_groups";

  /** The dismantle returns. */
  static final String RETURNS = "dismantle_returns";

  /** The SC Wiki key, which the P4K fills with the record's class name. */
  static final String SCWIKI_KEY = "scwiki_key";

  /** The produced item. */
  static final String OUTPUT_ITEM = "output_item_id";

  /** The name the blueprint shows, the produced item's. */
  static final String OUTPUT_NAME = "output_name";

  /** The produced item's GUID. */
  static final String PRODUCED_ITEM_GUID = "produced_item_guid";

  /** The blueprint category. */
  static final String CATEGORY = "category_id";

  /** The craft time the blueprint shows. */
  static final String CRAFT_TIME = "craft_time_seconds";

  /** Whether the blueprint shows as available by default. */
  static final String DEFAULT_AVAILABLE = "is_available_by_default";

  /** The dismantle time the blueprint shows. */
  static final String DISMANTLE_TIME = "dismantle_time_seconds";

  /** The dismantle efficiency the blueprint shows. */
  static final String DISMANTLE_EFFICIENCY = "dismantle_efficiency";

  /** The P4K's own craft time. */
  private static final String P4K_CRAFT_TIME = "p4k_craft_time_seconds";

  /** The P4K's own default availability. */
  private static final String P4K_DEFAULT_AVAILABLE = "p4k_default_available";

  /** The P4K's own dismantle time. */
  private static final String P4K_DISMANTLE_TIME = "p4k_dismantle_time_seconds";

  /** The P4K's own dismantle efficiency. */
  private static final String P4K_DISMANTLE_EFFICIENCY = "p4k_dismantle_efficiency";

  /**
   * Writes the P4K's own values of the led columns, a {@code null} included.
   *
   * @param row the blueprint
   */
  void mirrorOn(@NotNull Blueprint row) {
    row.setP4kCraftTimeSeconds(craftTimeSeconds);
    row.setP4kDefaultAvailable(defaultAvailable);
    row.setP4kDismantleTimeSeconds(dismantle == null ? null : dismantle.timeSeconds().value());
    row.setP4kDismantleEfficiency(dismantle == null ? null : dismantle.efficiency().value());
  }

  /**
   * Attests the origin of each led column that holds the value the record states for it, and
   * removes the attestation of each that holds another (REQ-P4K-085). The output name takes the
   * stricter origin of the link to the produced item and of the item's own name; a dismantle value
   * the stricter origin of the dismantle link and of the process's value. The recipe and the
   * dismantle returns are attested as one value each, over the values only the P4K writes ({@link
   * P4kRecipeOriginValues}).
   *
   * @param row the blueprint after the run's writes
   * @param blueprint the record
   */
  void attestOn(@NotNull Blueprint row, @NotNull P4kBlueprintDto blueprint) {
    P4kValueOrigin item = blueprint.producedItemGuid().origin();
    P4kValueOrigin craft = blueprint.craftTimeSeconds().origin();
    P4kValueOrigin available = blueprint.defaultAvailable().origin();
    P4kSourced<Integer> time =
        dismantleValue(blueprint, dismantle == null ? null : dismantle.timeSeconds());
    P4kSourced<Double> efficiency =
        dismantleValue(blueprint, dismantle == null ? null : dismantle.efficiency());
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(SCWIKI_KEY, row.getScwikiKey(), blueprint.key(), blueprint.identityOrigin())
            .confirm(OUTPUT_ITEM, row.getOutputItem(), producedItem, producedItemOrigin)
            .confirm(
                OUTPUT_NAME,
                row.getOutputName(),
                outputName,
                producedItemOrigin.and(itemNameOrigin()))
            .confirm(PRODUCED_ITEM_GUID, row.getProducedItemGuid(), producedItemGuid, item)
            .confirm(CATEGORY, row.getCategory(), category, blueprint.categoryGuid().origin())
            .confirm(CRAFT_TIME, row.getCraftTimeSeconds(), craftTimeSeconds, craft)
            .confirm(P4K_CRAFT_TIME, row.getP4kCraftTimeSeconds(), craftTimeSeconds, craft)
            .confirm(DEFAULT_AVAILABLE, row.getIsAvailableByDefault(), defaultAvailable, available)
            .confirm(
                P4K_DEFAULT_AVAILABLE, row.getP4kDefaultAvailable(), defaultAvailable, available)
            .confirm(DISMANTLE_TIME, row.getDismantleTimeSeconds(), time.value(), time.origin())
            .confirm(
                P4K_DISMANTLE_TIME, row.getP4kDismantleTimeSeconds(), time.value(), time.origin())
            .confirm(
                DISMANTLE_EFFICIENCY,
                row.getDismantleEfficiency(),
                efficiency.value(),
                efficiency.origin())
            .confirm(
                P4K_DISMANTLE_EFFICIENCY,
                row.getP4kDismantleEfficiency(),
                efficiency.value(),
                efficiency.origin())
            .confirm(
                RECIPE,
                P4kRecipeOriginValues.of(P4kBlueprintRecipe.stored(row)),
                P4kRecipeOriginValues.of(recipe),
                recipeOrigin)
            .confirm(
                RETURNS,
                P4kRecipeOriginValues.ofReturns(P4kBlueprintRecipe.storedReturns(row)),
                P4kRecipeOriginValues.ofReturns(returns),
                returnsOrigin));
  }

  /**
   * Returns the origin the produced item attests for the output name.
   *
   * @return the origin of the item's name while it holds the output name, else {@link
   *     P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  private P4kValueOrigin itemNameOrigin() {
    P4kValueOrigin origin =
        producedItem == null
            ? null
            : producedItem.getP4kValueOrigins().originOf(P4kReportColumns.NAME, outputName);
    return Objects.requireNonNullElse(origin, P4kValueOrigin.ENCRYPTED);
  }

  /**
   * Joins a value of the dismantle process with the link that names the process.
   *
   * @param blueprint the record
   * @param value the process's value, or {@code null} without a process
   * @param <T> the value type
   * @return the value with the stricter origin of the link and of the value
   */
  @NotNull
  private static <T> P4kSourced<T> dismantleValue(
      @NotNull P4kBlueprintDto blueprint, @Nullable P4kSourced<T> value) {
    P4kBlueprintDto.Dismantle link = blueprint.dismantle();
    return value == null || link == null
        ? P4kSourced.absent()
        : P4kSourced.of(value.value(), link.origin().and(value.origin()));
  }
}
