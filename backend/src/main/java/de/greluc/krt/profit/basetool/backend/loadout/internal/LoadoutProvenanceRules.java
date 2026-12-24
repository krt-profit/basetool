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
      try {
        entries.put(entry.key(), completed(entry, stored.entries().get(entry.key()), recipes));
      } catch (LoadoutRefusedException refusal) {
        refusals.add(refusal.getProblemCode(), entry.slot());
      }
    }
    refusals.throwIfAny();
    return wanted.withEntries(entries);
  }

  /**
   * Completes one changed entry.
   *
   * @param entry the entry
   * @param former the stored entry of its slot, or {@code null}
   * @param recipes the recipes by crafted item
   * @return the entry to store
   * @throws LoadoutRefusedException when it states what its slot cannot have
   */
  private static @NotNull SlotEntry completed(
      @NotNull SlotEntry entry,
      @Nullable SlotEntry former,
      @NotNull Map<UUID, List<CraftingRecipe>> recipes) {
    Provenance stated = entry.provenance();
    UUID itemId = entry.itemId();
    if (stated == null) {
      return entry;
    }
    if (itemId == null || (!stated.crafted() && stated.statesCrafting())) {
      throw refused(LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED, entry);
    }
    if (!stated.crafted()) {
      return entry;
    }
    Provenance before =
        former != null && itemId.equals(former.itemId()) && former.provenance() != null
            ? former.provenance()
            : Provenance.UNKNOWN;
    CraftingRecipe recipe = recipe(entry, stated, before, recipes.getOrDefault(itemId, List.of()));
    return entry.with(
        new Provenance(
            stated.acquisition(),
            recipe == null ? null : recipe.blueprintGuid(),
            qualities(entry, stated, before, recipe)));
  }

  /**
   * Finds the recipe of a crafted part.
   *
   * @param entry the entry
   * @param stated what it states
   * @param before what is stored about the same part
   * @param options the recipes that craft it
   * @return the recipe, or {@code null} when the catalogue knows none
   * @throws LoadoutRefusedException when the stated blueprint does not craft the part, or none is
   *     stated and there are several
   */
  private static @Nullable CraftingRecipe recipe(
      @NotNull SlotEntry entry,
      @NotNull Provenance stated,
      @NotNull Provenance before,
      @NotNull List<CraftingRecipe> options) {
    UUID named = stated.blueprintGuid();
    for (CraftingRecipe option : options) {
      if (option.blueprintGuid().equals(named)) {
        return option;
      }
    }
    if (named != null && !named.equals(before.blueprintGuid())) {
      throw refused(LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_OF_PART, entry);
    }
    if (options.size() > 1) {
      throw refused(LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_NAMED, entry);
    }
    return options.isEmpty() ? null : options.getFirst();
  }

  /**
   * Picks the qualities to store.
   *
   * @param entry the entry
   * @param stated what it states
   * @param before what is stored about the same part
   * @param recipe the recipe, or {@code null}
   * @return the qualities on positions of the recipe
   * @throws LoadoutRefusedException when a quality is on a position the recipe lacks and never
   *     stood there
   */
  private static @NotNull Map<BlueprintRecipePosition, Integer> qualities(
      @NotNull SlotEntry entry,
      @NotNull Provenance stated,
      @NotNull Provenance before,
      @Nullable CraftingRecipe recipe) {
    UUID recipeGuid = recipe == null ? null : recipe.blueprintGuid();
    if (stated.blueprintGuid() != null && !stated.blueprintGuid().equals(recipeGuid)) {
      return Map.of();
    }
    Set<BlueprintRecipePosition> taken = recipe == null ? Set.of() : recipe.qualityPositions();
    Set<BlueprintRecipePosition> outdated =
        recipeGuid != null && recipeGuid.equals(before.blueprintGuid())
            ? before.qualities().keySet()
            : Set.of();
    Map<BlueprintRecipePosition, Integer> kept = new LinkedHashMap<>();
    stated
        .qualities()
        .forEach((position, quality) -> {
          if (taken.contains(position)) {
            kept.put(position, quality);
          } else if (!outdated.contains(position)) {
            throw refused(LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED, entry);
          }
        });
    return Collections.unmodifiableMap(kept);
  }

  /**
   * Builds the refusal of an entry.
   *
   * @param code the rule it breaks
   * @param entry the entry
   * @return the refusal naming its slot
   */
  private static @NotNull LoadoutRefusedException refused(
      @NotNull LoadoutProblemCode code, @NotNull SlotEntry entry) {
    return new LoadoutRefusedException(code, List.of(entry.slot()));
  }
}
