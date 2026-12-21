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
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintDismantleReturn;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintPoolFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every blueprint, with its recipe and dismantle returns, and of every blueprint
 * pool for the exchange catalogue snapshots (REQ-CATX-018, REQ-CATX-020); game texts other than the
 * display name stay behind.
 */
@Service
@RequiredArgsConstructor
class CatalogueBlueprintReaderService implements CatalogueBlueprintReader {

  private final CatalogueBlueprintFactsRepository blueprints;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueBlueprintFacts> allBlueprints() {
    return blueprints.findAllWithCategory().stream()
        .map(CatalogueBlueprintReaderService::facts)
        .toList();
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueBlueprintPoolFacts> allPools() {
    Map<UUID, UUID> blueprintIds = new HashMap<>();
    for (Blueprint blueprint : blueprints.findAllWithCategory()) {
      if (blueprint.getP4kUuid() != null) {
        blueprintIds.put(blueprint.getP4kUuid(), blueprint.getId());
      }
    }
    return blueprints.findAllPoolsWithSlots().stream()
        .map(pool -> pool(pool, blueprintIds))
        .toList();
  }

  /**
   * Builds one blueprint's facts.
   *
   * @param row the blueprint
   * @return the facts
   */
  @NotNull
  private static CatalogueBlueprintFacts facts(@NotNull Blueprint row) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    GameItem item = row.getOutputItem();
    BlueprintCategory category = row.getCategory();
    return new CatalogueBlueprintFacts(
        row.getId(),
        row.getP4kUuid(),
        CatalogueAttested.of(origins, P4kBlueprintValues.SCWIKI_KEY, row.getScwikiKey()),
        row.getOutputName(),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.OUTPUT_ITEM, item == null ? null : item.getId()),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.PRODUCED_ITEM_GUID, row.getProducedItemGuid()),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.CATEGORY, category == null ? null : category.getId()),
        category == null ? null : category.getP4kUuid(),
        CatalogueAttested.of(origins, P4kBlueprintValues.CRAFT_TIME, row.getCraftTimeSeconds()),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.DEFAULT_AVAILABLE, row.getIsAvailableByDefault()),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.DISMANTLE_TIME, row.getDismantleTimeSeconds()),
        CatalogueAttested.of(
            origins, P4kBlueprintValues.DISMANTLE_EFFICIENCY, row.getDismantleEfficiency()),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt(),
        row.getScwikiUuid() != null,
        row.getScwikiDeletedAt(),
        new CatalogueAttested<>(
            recipe(row),
            originOf(
                origins,
                P4kBlueprintValues.RECIPE,
                P4kRecipeOriginValues.of(P4kBlueprintRecipe.stored(row)))),
        new CatalogueAttested<>(
            row.getDismantleReturns().stream().map(CatalogueBlueprintReaderService::ret).toList(),
            originOf(
                origins,
                P4kBlueprintValues.RETURNS,
                P4kRecipeOriginValues.ofReturns(P4kBlueprintRecipe.storedReturns(row)))));
  }

  /**
   * Reads the origin the import attested for a column's value, fail-closed.
   *
   * @param origins the row's attestations
   * @param column the column
   * @param attested the value the attestation covers
   * @return the origin, {@link P4kValueOrigin#ENCRYPTED} when none is attested
   */
  @NotNull
  private static P4kValueOrigin originOf(
      @NotNull P4kValueOrigins origins, @NotNull String column, @Nullable Object attested) {
    return CatalogueAttested.of(origins, column, attested).origin();
  }

  /**
   * Reads a blueprint's stored recipe, whichever source wrote it.
   *
   * @param row the blueprint
   * @return the recipe, or {@code null} when the blueprint stores none
   */
  @Nullable
  private static CatalogueBlueprintRecipeFacts recipe(@NotNull Blueprint row) {
    List<BlueprintRequirementGroup> groups = row.getRequirementGroups();
    List<BlueprintRequirementModifier> recipeModifiers = row.getRecipeModifiers();
    if (groups.isEmpty() && recipeModifiers.isEmpty() && row.getRequiredGroupCount() == null) {
      return null;
    }
    IdentityHashMap<BlueprintRequirementGroup, List<CatalogueBlueprintRecipeFacts.Ingredient>>
        lines = new IdentityHashMap<>();
    for (BlueprintIngredient line : row.getIngredients()) {
      if (line.getRequirementGroup() != null) {
        lines
            .computeIfAbsent(line.getRequirementGroup(), _ -> new ArrayList<>())
            .add(ingredient(line));
      }
    }
    return new CatalogueBlueprintRecipeFacts(
        row.getRequiredGroupCount(),
        recipeModifiers.stream().map(CatalogueBlueprintReaderService::modifier).toList(),
        groups.stream()
            .map(group ->
                new CatalogueBlueprintRecipeFacts.Group(
                    group.getGroupKey(),
                    group.isOptional(),
                    group.getRequiredCount(),
                    group.getModifiers().stream()
                        .map(CatalogueBlueprintReaderService::modifier)
                        .toList(),
                    lines.getOrDefault(group, List.of())))
            .toList());
  }

  /**
   * Reads a stored modifier without its label.
   *
   * @param modifier the modifier
   * @return its facts
   */
  @NotNull
  private static CatalogueBlueprintRecipeFacts.Modifier modifier(
      @NotNull BlueprintRequirementModifier modifier) {
    return new CatalogueBlueprintRecipeFacts.Modifier(
        modifier.getPropertyGuid(),
        modifier.getPropertyKey(),
        modifier.getValueKind(),
        modifier.getQualityMin(),
        modifier.getQualityMax(),
        modifier.getModifierAtMinQuality(),
        modifier.getModifierAtMaxQuality(),
        modifier.getSegments().stream()
            .map(segment ->
                new CatalogueBlueprintRecipeFacts.Segment(
                    segment.getQualityMin(),
                    segment.getQualityMax(),
                    segment.getModifierAtStart(),
                    segment.getModifierAtEnd()))
            .toList());
  }

  /**
   * Reads a stored ingredient without its name.
   *
   * @param line the ingredient
   * @return its facts
   */
  @NotNull
  private static CatalogueBlueprintRecipeFacts.Ingredient ingredient(
      @NotNull BlueprintIngredient line) {
    return new CatalogueBlueprintRecipeFacts.Ingredient(
        line.getKind(),
        line.getP4kResourceGuid(),
        line.getP4kItemGuid(),
        idOf(line.getMaterial()),
        idOf(line.getGameItem()),
        line.getQuantityScu(),
        line.getQuantityUnits(),
        line.getMinQuality());
  }

  /**
   * Reads a stored dismantle return without its name.
   *
   * @param line the return
   * @return its facts
   */
  @NotNull
  private static CatalogueBlueprintRecipeFacts.Return ret(@NotNull BlueprintDismantleReturn line) {
    return new CatalogueBlueprintRecipeFacts.Return(
        line.getP4kResourceGuid(), idOf(line.getMaterial()), line.getQuantityScu());
  }

  /**
   * Builds one pool's facts.
   *
   * @param pool the pool
   * @param blueprintIds the blueprints' Basetool ids by P4K GUID
   * @return the facts
   */
  @NotNull
  private static CatalogueBlueprintPoolFacts pool(
      @NotNull BlueprintPool pool, @NotNull Map<UUID, UUID> blueprintIds) {
    P4kValueOrigins origins = pool.getP4kValueOrigins();
    return new CatalogueBlueprintPoolFacts(
        pool.getId(),
        pool.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, pool.getClassName()),
        CatalogueAttested.of(
            origins, P4kBlueprintPoolReconciler.TOTAL_WEIGHT, pool.getTotalWeight()),
        pool.getSlots().stream()
            .map(slot ->
                new CatalogueBlueprintPoolFacts.Slot(
                    slot == null ? null : slot.blueprintGuid(),
                    slot == null || slot.blueprintGuid() == null
                        ? null
                        : blueprintIds.get(slot.blueprintGuid()),
                    slot == null ? null : slot.weight(),
                    slot == null || slot.p4kValueOrigin() == null
                        ? P4kValueOrigin.ENCRYPTED
                        : slot.p4kValueOrigin()))
            .toList(),
        pool.getP4kDeletedAt(),
        pool.getP4kHiddenAt());
  }

  /**
   * Returns an entity's id.
   *
   * @param entity the entity, or {@code null}
   * @return its id, or {@code null}
   */
  @Nullable
  private static UUID idOf(@Nullable AbstractEntity<UUID> entity) {
    return entity == null ? null : entity.getId();
  }
}
