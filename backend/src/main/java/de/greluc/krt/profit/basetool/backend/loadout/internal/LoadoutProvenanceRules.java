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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipeReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Checks and completes what a save records about how the member got a part (REQ-LOADOUT-007). An
 * entry that stays as it was is left alone; one that is saved anew loses the qualities whose
 * blueprint or position the current Build lacks (REQ-LOADOUT-017).
 */
@Component
@RequiredArgsConstructor
class LoadoutProvenanceRules {

  private final CraftingRecipeReader recipeReader;

  /**
   * Completes the changed entries of a save.
   *
   * @param stored the stored equipment
   * @param wanted the equipment asked for
   * @return the equipment with the blueprint of every newly saved crafted part and without outdated
   *     qualities
   * @throws LoadoutRefusedException when a changed entry states an acquisition, a blueprint or a
   *     quality its slot cannot have
   */
  @NotNull
  LoadoutEquipment completed(@NotNull LoadoutEquipment stored, @NotNull LoadoutEquipment wanted) {
    List<SlotEntry> changed = SlotChanges.between(stored.entries(), wanted.entries()).written();
    Map<UUID, List<CraftingRecipe>> recipes =
        recipeReader.recipesOf(
            changed.stream()
                .filter(SlotEntry::crafted)
                .map(SlotEntry::itemId)
                .collect(Collectors.toSet()));
    Map<String, SlotEntry> entries = new TreeMap<>(wanted.entries());
    LoadoutRefusals refusals = new LoadoutRefusals();
    for (SlotEntry entry : changed) {
      Provenance before = recorded(entry, stored.entries().get(entry.key()));
      List<CraftingRecipe> options =
          entry.itemId() == null ? List.of() : recipes.getOrDefault(entry.itemId(), List.of());
      LoadoutProblemCode broken = brokenRule(entry, before, options);
      if (broken != null) {
        refusals.add(broken, entry.slot());
      } else if (entry.provenance() != null && entry.provenance().crafted()) {
        entries.put(entry.key(), entry.with(completedRecord(entry.provenance(), options)));
      }
    }
    refusals.throwIfAny();
    return wanted.withEntries(entries);
  }

  /**
   * Reads what is recorded about the part an entry names.
   *
   * @param entry the entry
   * @param former the stored entry of its slot, or {@code null}
   * @return the stored record of the same part, or {@link Provenance#UNKNOWN}
   */
  private static @NotNull Provenance recorded(
      @NotNull SlotEntry entry, @Nullable SlotEntry former) {
    return former != null
            && former.itemId() != null
            && former.itemId().equals(entry.itemId())
            && former.provenance() != null
        ? former.provenance()
        : Provenance.UNKNOWN;
  }

  /**
   * Finds the rule an entry breaks with what it states about its part.
   *
   * @param entry the entry
   * @param before what is stored about the same part
   * @param options the recipes that craft it
   * @return the rule, or {@code null} when its slot can have what it states
   */
  private static @Nullable LoadoutProblemCode brokenRule(
      @NotNull SlotEntry entry, @NotNull Provenance before, @NotNull List<CraftingRecipe> options) {
    Provenance stated = entry.provenance();
    if (stated == null) {
      return null;
    }
    if (entry.itemId() == null || (!stated.crafted() && stated.statesCrafting())) {
      return LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED;
    }
    if (!stated.crafted()) {
      return null;
    }
    UUID named = stated.blueprintGuid();
    CraftingRecipe recipe = recipe(stated, options);
    boolean found = recipe != null && recipe.blueprintGuid().equals(named);
    if (named != null && !found && !named.equals(before.blueprintGuid())) {
      return LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_OF_PART;
    }
    if (recipe == null && options.size() > 1) {
      return LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_NAMED;
    }
    return statesForeignPosition(stated, before, recipe)
        ? LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED
        : null;
  }

  /**
   * Completes what an entry that breaks no rule states about its crafted part.
   *
   * @param stated what the entry states
   * @param options the recipes that craft the part
   * @return the record to store
   */
  private static @NotNull Provenance completedRecord(
      @NotNull Provenance stated, @NotNull List<CraftingRecipe> options) {
    CraftingRecipe recipe = recipe(stated, options);
    return new Provenance(
        stated.acquisition(),
        recipe == null ? null : recipe.blueprintGuid(),
        qualities(stated, recipe));
  }

  /**
   * Finds the recipe a crafted part was made by.
   *
   * @param stated what the entry states
   * @param options the recipes that craft the part
   * @return the stated recipe, or the only one; {@code null} when neither is known
   */
  private static @Nullable CraftingRecipe recipe(
      @NotNull Provenance stated, @NotNull List<CraftingRecipe> options) {
    for (CraftingRecipe option : options) {
      if (option.blueprintGuid().equals(stated.blueprintGuid())) {
        return option;
      }
    }
    return options.size() == 1 ? options.getFirst() : null;
  }

  /**
   * Tells whether a quality is on a position the recipe lacks and never stood there.
   *
   * @param stated what the entry states
   * @param before what is stored about the same part
   * @param recipe the recipe, or {@code null}
   * @return {@code true} for such a position; never for qualities of a blueprint that is gone
   */
  private static boolean statesForeignPosition(
      @NotNull Provenance stated, @NotNull Provenance before, @Nullable CraftingRecipe recipe) {
    if (statesGoneBlueprint(stated, recipe)) {
      return false;
    }
    Set<BlueprintRecipePosition> known = new HashSet<>();
    if (recipe != null) {
      known.addAll(recipe.qualityPositions());
      if (recipe.blueprintGuid().equals(before.blueprintGuid())) {
        known.addAll(before.qualities().keySet());
      }
    }
    return !known.containsAll(stated.qualities().keySet());
  }

  /**
   * Picks the qualities to store.
   *
   * @param stated what the entry states
   * @param recipe the recipe, or {@code null}
   * @return the qualities on positions of the recipe
   */
  private static @NotNull Map<BlueprintRecipePosition, Integer> qualities(
      @NotNull Provenance stated, @Nullable CraftingRecipe recipe) {
    if (recipe == null || statesGoneBlueprint(stated, recipe)) {
      return Map.of();
    }
    Map<BlueprintRecipePosition, Integer> kept = new LinkedHashMap<>(stated.qualities());
    kept.keySet().retainAll(recipe.qualityPositions());
    return Collections.unmodifiableMap(kept);
  }

  private static boolean statesGoneBlueprint(
      @NotNull Provenance stated, @Nullable CraftingRecipe recipe) {
    return stated.blueprintGuid() != null
        && (recipe == null || !stated.blueprintGuid().equals(recipe.blueprintGuid()));
  }
}
