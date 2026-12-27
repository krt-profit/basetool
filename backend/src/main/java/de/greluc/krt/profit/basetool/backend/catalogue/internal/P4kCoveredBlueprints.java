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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Decides, before the run writes a blueprint, which blueprints naming an item another item's row
 * covers (REQ-P4K-054) are linked to that row (REQ-P4K-028). An item without a blueprint of its own
 * takes the one its covered records name, of several identical ones a stored one before a new one
 * and one held for review last; a blueprint already linked to it or made for it keeps its place, an
 * identical one is left out as a duplicate, and one with another recipe or craft time is a
 * conflict, as is every other blueprint beside a linked one. The outcome does not depend on the
 * order of the catalogue.
 */
final class P4kCoveredBlueprints {

  /** The outcome of each blueprint naming a covered item. */
  @NotNull private final IdentityHashMap<P4kBlueprintDto, Outcome> outcomes;

  /**
   * Keeps the outcomes.
   *
   * @param outcomes the outcome of each blueprint naming a covered item, by record identity
   */
  private P4kCoveredBlueprints(@NotNull IdentityHashMap<P4kBlueprintDto, Outcome> outcomes) {
    this.outcomes = outcomes;
  }

  /**
   * What becomes of a blueprint naming a covered item.
   *
   * @param covering the item whose row covers the named one, with the origin of the coverage
   * @param linked whether the blueprint is linked to the covering item
   * @param rivals the keys of the item's blueprints it is in conflict with, empty without a
   *     conflict
   */
  record Outcome(
      @NotNull P4kSourced<GameItem> covering,
      boolean linked,
      @NotNull @Unmodifiable List<String> rivals) {

    /**
     * Whether the blueprint repeats one its covering item has.
     *
     * @return {@code true} for a blueprint neither linked nor in conflict
     */
    boolean isDuplicate() {
      return !linked && rivals.isEmpty();
    }
  }

  /**
   * The place of a listed blueprint among the stored ones.
   *
   * @param rows the stored blueprints that stand for the record: the one it matches, or those it is
   *     held for
   * @param held whether the record is held for review, so that the run neither matches nor creates
   *     a row for it
   */
  record Place(@NotNull @Unmodifiable List<Blueprint> rows, boolean held) {

    /** The place of a record no stored blueprint stands for. */
    static final Place FREE = new Place(List.of(), false);

    /**
     * Copies the rows.
     *
     * @param rows the stored blueprints
     * @param held whether the record is held for review
     */
    Place {
      rows = List.copyOf(rows);
    }

    /** Ranks the places by how surely the run keeps the record as a blueprint. */
    private int rank() {
      if (held) {
        return 2;
      }
      return rows.isEmpty() ? 1 : 0;
    }

    /**
     * Returns the items the record's stored blueprints are linked to; a row the record is held for
     * counts only while the run keeps it.
     *
     * @param kept the stored blueprints the run does not drop
     * @return the items
     */
    @NotNull
    @Unmodifiable
    List<GameItem> links(@NotNull Set<Blueprint> kept) {
      return rows.stream()
          .filter(row -> !held || kept.contains(row))
          .map(Blueprint::getOutputItem)
          .filter(Objects::nonNull)
          .toList();
    }
  }

  /**
   * One blueprint of the catalogue as the run sees it.
   *
   * @param blueprint the record
   * @param reader the record's recipe reader
   * @param item the item the run resolves the record's produced item to, or {@code null}
   * @param covering the item whose row covers the produced item, or {@code null}
   * @param place the record's place among the stored blueprints
   */
  record Listed(
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kBlueprintRecipeReader reader,
      @Nullable GameItem item,
      @Nullable P4kSourced<GameItem> covering,
      @NotNull Place place) {

    /**
     * Reads what the blueprint is compared by.
     *
     * @return the key, the craft time and the recipe
     */
    @NotNull
    private Recipe recipe() {
      return new Recipe(
          blueprint.key(), blueprint.craftTimeSeconds().value(), reader.recipe().value());
    }

    /**
     * Whether a stored blueprint of the record that stays is linked to the covering item already.
     *
     * @param kept the stored blueprints the run does not drop
     * @return {@code true} when its output item is the covering one
     */
    private boolean isLinked(@NotNull Set<Blueprint> kept) {
      return covering != null && place.links(kept).contains(covering.value());
    }
  }

  /**
   * What two blueprints of one item are compared by.
   *
   * @param key the blueprint's key, or {@code null}
   * @param craftTimeSeconds the craft time, or {@code null} when unknown
   * @param recipe the P4K's recipe, or {@code null} when unknown
   */
  private record Recipe(
      @Nullable String key,
      @Nullable Integer craftTimeSeconds,
      @Nullable P4kBlueprintRecipe recipe) {

    /**
     * Whether both blueprints take the same ingredients and the same time; an unknown value equals
     * none.
     *
     * @param other the other blueprint
     * @return {@code true} when both values are known and equal
     */
    private boolean isSameAs(@NotNull Recipe other) {
      return craftTimeSeconds != null
          && craftTimeSeconds.equals(other.craftTimeSeconds)
          && recipe != null
          && other.recipe != null
          && recipe.matches(other.recipe)
          && other.recipe.matches(recipe);
    }
  }

  /**
   * The blueprints around one covering item.
   *
   * @param candidates the listed blueprints naming a record the item's row covers
   * @param own the item's other blueprints
   */
  private record Family(@NotNull List<Listed> candidates, @NotNull List<Recipe> own) {}

  /**
   * Decides over every blueprint naming a covered item.
   *
   * @param listed the catalogue's blueprints
   * @param kept the stored blueprints the run does not drop
   * @return the outcomes
   */
  @NotNull
  static P4kCoveredBlueprints of(@NotNull List<Listed> listed, @NotNull Set<Blueprint> kept) {
    Map<Object, Family> families = new HashMap<>();
    Set<Blueprint> matched = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Listed candidate : listed) {
      if (candidate.covering() != null) {
        families
            .computeIfAbsent(
                keyOf(Objects.requireNonNull(candidate.covering().value())),
                _ -> new Family(new ArrayList<>(), new ArrayList<>()))
            .candidates()
            .add(candidate);
      }
      if (candidate.covering() != null || candidate.item() != null) {
        matched.addAll(candidate.place().rows());
      }
    }
    for (Listed other : listed) {
      Family family = other.item() == null ? null : families.get(keyOf(other.item()));
      if (family != null) {
        family.own().add(other.recipe());
      }
    }
    for (Blueprint row : kept) {
      Family family = row.getOutputItem() == null ? null : families.get(keyOf(row.getOutputItem()));
      if (family != null && !matched.contains(row)) {
        family.own().add(stored(row));
      }
    }
    IdentityHashMap<P4kBlueprintDto, Outcome> outcomes = new IdentityHashMap<>();
    families.values().forEach(family -> decide(family, kept, outcomes));
    return new P4kCoveredBlueprints(outcomes);
  }

  /**
   * Returns the outcome of a blueprint.
   *
   * @param blueprint the record
   * @return its outcome, or {@code null} when it names no covered item
   */
  @Nullable
  Outcome outcome(@NotNull P4kBlueprintDto blueprint) {
    return outcomes.get(blueprint);
  }

  /**
   * Decides over the candidates of one covering item.
   *
   * @param family the item's blueprints
   * @param kept the stored blueprints the run does not drop
   * @param outcomes receives the outcome of each candidate
   */
  private static void decide(
      @NotNull Family family,
      @NotNull Set<Blueprint> kept,
      @NotNull IdentityHashMap<P4kBlueprintDto, Outcome> outcomes) {
    List<Listed> candidates =
        family.candidates().stream()
            .sorted(
                Comparator.<Listed>comparingInt(candidate -> candidate.place().rank())
                    .thenComparing(
                        candidate -> candidate.blueprint().parsedGuid(),
                        Comparator.nullsLast(Comparator.<UUID>naturalOrder())))
            .toList();
    if (candidates.size() == 1 && family.own().isEmpty()) {
      put(candidates.getFirst(), true, List.of(), outcomes);
      return;
    }
    List<Recipe> recipes = candidates.stream().map(Listed::recipe).toList();
    if (family.own().isEmpty()
        && candidates.stream().noneMatch(candidate -> candidate.isLinked(kept))) {
      boolean alike = recipes.stream().allMatch(recipes.getFirst()::isSameAs);
      for (int index = 0; index < candidates.size(); index++) {
        put(
            candidates.get(index),
            alike && index == 0,
            alike ? List.of() : rivals(recipes.get(index), without(recipes, index)),
            outcomes);
      }
      return;
    }
    for (int index = 0; index < candidates.size(); index++) {
      Recipe recipe = recipes.get(index);
      List<Recipe> holders = new ArrayList<>(family.own());
      for (int other = 0; other < candidates.size(); other++) {
        if (other != index && candidates.get(other).isLinked(kept)) {
          holders.add(recipes.get(other));
        }
      }
      boolean linked = candidates.get(index).isLinked(kept);
      boolean duplicate = !linked && holders.stream().anyMatch(recipe::isSameAs);
      List<String> rivals = linked ? keys(holders) : rivals(recipe, holders);
      put(candidates.get(index), linked, duplicate ? List.of() : rivals, outcomes);
    }
  }

  /**
   * Returns the blueprints beside one of them.
   *
   * @param recipes the blueprints
   * @param index the place of the one left out
   * @return the others, in their order
   */
  @NotNull
  private static List<Recipe> without(@NotNull List<Recipe> recipes, int index) {
    List<Recipe> others = new ArrayList<>(recipes);
    others.remove(index);
    return others;
  }

  /**
   * Names the blueprints that differ from one.
   *
   * @param recipe the blueprint
   * @param others the blueprints it is compared with
   * @return the keys of the differing ones, sorted
   */
  @NotNull
  @Unmodifiable
  private static List<String> rivals(@NotNull Recipe recipe, @NotNull List<Recipe> others) {
    return keys(others.stream().filter(other -> !recipe.isSameAs(other)).toList());
  }

  /**
   * Names blueprints for the report.
   *
   * @param recipes the blueprints
   * @return their keys, sorted
   */
  @NotNull
  @Unmodifiable
  private static List<String> keys(@NotNull List<Recipe> recipes) {
    return recipes.stream()
        .map(other -> Objects.requireNonNullElse(other.key(), "?"))
        .distinct()
        .sorted()
        .toList();
  }

  /**
   * Keeps the outcome of one candidate.
   *
   * @param candidate the candidate
   * @param linked whether it is linked to the covering item
   * @param rivals the keys of the item's blueprints it is in conflict with
   * @param outcomes receives the outcome
   */
  private static void put(
      @NotNull Listed candidate,
      boolean linked,
      @NotNull List<String> rivals,
      @NotNull IdentityHashMap<P4kBlueprintDto, Outcome> outcomes) {
    outcomes.put(
        candidate.blueprint(),
        new Outcome(Objects.requireNonNull(candidate.covering()), linked, rivals));
  }

  /**
   * Reads what a stored blueprint is compared by.
   *
   * @param row the blueprint
   * @return its key, craft time and P4K recipe
   */
  @NotNull
  private static Recipe stored(@NotNull Blueprint row) {
    return new Recipe(
        row.getScwikiKey(), row.getCraftTimeSeconds(), P4kBlueprintRecipe.stored(row));
  }

  /**
   * Returns the key an item is grouped by.
   *
   * @param item the item
   * @return its id, or the unsaved row itself in a preview
   */
  @NotNull
  private static Object keyOf(@NotNull GameItem item) {
    return item.getId() == null ? item : item.getId();
  }
}
