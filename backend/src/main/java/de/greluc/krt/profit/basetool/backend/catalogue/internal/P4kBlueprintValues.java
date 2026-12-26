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
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values the P4K leads on one blueprint (REQ-P4K-027).
 *
 * @param producedItem the item the run links the blueprint to, or {@code null}
 * @param producedItemOrigin the origin of that link
 * @param producedItemGuid the produced item's GUID
 * @param outputName the produced item's name the run leads, or {@code null}
 * @param category the blueprint category the run resolved
 * @param craftTimeSeconds the first tier's craft time
 * @param defaultAvailable whether a player has the blueprint by default
 * @param dismantleTimeSeconds the dismantle time of the process the blueprint names
 * @param dismantleEfficiency the efficiency of that process
 * @param recipe the first tier's recipe
 * @param returns the dismantle returns
 */
record P4kBlueprintValues(
    @Nullable GameItem producedItem,
    @NotNull P4kValueOrigin producedItemOrigin,
    @NotNull P4kSourced<UUID> producedItemGuid,
    @Nullable String outputName,
    @NotNull P4kSourced<BlueprintCategory> category,
    @NotNull P4kSourced<Integer> craftTimeSeconds,
    @NotNull P4kSourced<Boolean> defaultAvailable,
    @NotNull P4kSourced<Integer> dismantleTimeSeconds,
    @NotNull P4kSourced<Double> dismantleEfficiency,
    @NotNull P4kSourced<P4kBlueprintRecipe> recipe,
    @NotNull P4kSourced<List<P4kBlueprintRecipe.Return>> returns) {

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
   * Takes a recipe and dismantle returns with a text no column holds as unreadable (REQ-P4K-003).
   *
   * @param producedItem the produced item
   * @param producedItemGuid the produced item's GUID
   * @param outputName the output name
   * @param category the category
   * @param craftTimeSeconds the craft time
   * @param defaultAvailable the default availability
   * @param dismantleTimeSeconds the dismantle time
   * @param dismantleEfficiency the dismantle efficiency
   * @param recipe the recipe
   * @param returns the dismantle returns
   */
  P4kBlueprintValues {
    recipe = fitting(recipe, (row, stated) -> stated.writeTo(row));
    returns = fitting(returns, P4kBlueprintRecipe::writeReturns);
  }

  @NotNull
  private static <T> P4kSourced<T> fitting(
      @NotNull P4kSourced<T> stated, @NotNull BiConsumer<Blueprint, T> writer) {
    return stated.map(value -> {
      Blueprint trial = new Blueprint();
      writer.accept(trial, value);
      return P4kColumnLimits.isStorable(trial) ? value : null;
    });
  }

  /**
   * Writes the P4K's own values of the led columns: a value the source leaves out clears its
   * column, one the catalogue cannot read or does not tell about keeps the stored one
   * (REQ-P4K-003).
   *
   * @param row the blueprint
   */
  void mirrorOn(@NotNull Blueprint row) {
    mirror(craftTimeSeconds, row::setP4kCraftTimeSeconds);
    mirror(defaultAvailable, row::setP4kDefaultAvailable);
    mirror(dismantleTimeSeconds, row::setP4kDismantleTimeSeconds);
    mirror(dismantleEfficiency, row::setP4kDismantleEfficiency);
  }

  /**
   * Lists the columns whose value the catalogue states but cannot read.
   *
   * @return the columns
   */
  @NotNull
  @Unmodifiable
  List<String> unreadable() {
    Map<String, P4kSourced<?>> values = new LinkedHashMap<>();
    values.put(PRODUCED_ITEM_GUID, producedItemGuid);
    values.put(CATEGORY, category);
    values.put(CRAFT_TIME, craftTimeSeconds);
    values.put(DEFAULT_AVAILABLE, defaultAvailable);
    values.put(DISMANTLE_TIME, dismantleTimeSeconds);
    values.put(DISMANTLE_EFFICIENCY, dismantleEfficiency);
    values.put(RECIPE, recipe);
    values.put(RETURNS, returns);
    return values.entrySet().stream()
        .filter(entry -> entry.getValue().gap() == P4kGap.UNREADABLE)
        .map(Map.Entry::getKey)
        .toList();
  }

  private static <T> void mirror(
      @NotNull P4kSourced<T> value, @NotNull Consumer<@Nullable T> setter) {
    if (!value.keepsStored()) {
      setter.accept(value.value());
    }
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
    P4kValueOrigins origins =
        row.getP4kValueOrigins()
            .confirm(SCWIKI_KEY, row.getScwikiKey(), blueprint.key(), blueprint.identityOrigin())
            .confirm(OUTPUT_ITEM, row.getOutputItem(), producedItem, producedItemOrigin)
            .confirm(
                OUTPUT_NAME,
                row.getOutputName(),
                outputName,
                producedItemOrigin.and(itemNameOrigin()))
            .confirm(
                RECIPE,
                P4kRecipeOriginValues.of(P4kBlueprintRecipe.stored(row)),
                P4kRecipeOriginValues.of(recipe.value()),
                recipe.origin())
            .confirm(
                RETURNS,
                P4kRecipeOriginValues.ofReturns(P4kBlueprintRecipe.storedReturns(row)),
                P4kRecipeOriginValues.ofReturns(returns.value()),
                returns.origin());
    origins = confirm(origins, PRODUCED_ITEM_GUID, row.getProducedItemGuid(), producedItemGuid);
    origins = confirm(origins, CATEGORY, row.getCategory(), category);
    origins = confirm(origins, CRAFT_TIME, row.getCraftTimeSeconds(), craftTimeSeconds);
    origins = confirm(origins, P4K_CRAFT_TIME, row.getP4kCraftTimeSeconds(), craftTimeSeconds);
    origins = confirm(origins, DEFAULT_AVAILABLE, row.getIsAvailableByDefault(), defaultAvailable);
    origins =
        confirm(origins, P4K_DEFAULT_AVAILABLE, row.getP4kDefaultAvailable(), defaultAvailable);
    origins = confirm(origins, DISMANTLE_TIME, row.getDismantleTimeSeconds(), dismantleTimeSeconds);
    origins =
        confirm(
            origins, P4K_DISMANTLE_TIME, row.getP4kDismantleTimeSeconds(), dismantleTimeSeconds);
    origins =
        confirm(origins, DISMANTLE_EFFICIENCY, row.getDismantleEfficiency(), dismantleEfficiency);
    row.setP4kValueOrigins(
        confirm(
            origins,
            P4K_DISMANTLE_EFFICIENCY,
            row.getP4kDismantleEfficiency(),
            dismantleEfficiency));
  }

  @NotNull
  private static <T> P4kValueOrigins confirm(
      @NotNull P4kValueOrigins origins,
      @NotNull String column,
      @Nullable T stored,
      @NotNull P4kSourced<T> value) {
    return origins.confirm(column, stored, value.value(), value.origin());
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
}
