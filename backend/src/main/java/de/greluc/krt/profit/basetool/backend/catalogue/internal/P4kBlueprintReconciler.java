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
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDismantleProcessDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reconciles the catalogue's {@code blueprints} with {@code blueprint} (REQ-P4K-027…029, ADR-0340):
 * match by P4K GUID, SC Wiki UUID and {@code scwiki_key}; the P4K leads the produced item and its
 * GUID, the category, the craft time, {@code defaultAvailable}, the dismantle time and efficiency,
 * the recipe of the first tier and the dismantle returns; an output name an APPLY replaces stays a
 * name of the product (REQ-P4K-079). With the run's seeding box ticked an unmatched blueprint is
 * created when its produced item exists or the run creates it; every other unmatched blueprint is
 * reported {@code UNMATCHED}. {@link P4kCoveredBlueprints} decides over the blueprints of covered
 * items.
 */
@Component
@RequiredArgsConstructor
public class P4kBlueprintReconciler {

  private final BlueprintRepository blueprintRepository;
  private final MaterialRepository materialRepository;
  private final P4kReviewCaseRepository reviewCaseRepository;
  private final BlueprintNameNormalizer nameNormalizer;

  /**
   * Reconciles every blueprint; the items, the commodities and the blueprint categories must be
   * reconciled first.
   *
   * @param catalogue the catalogue
   * @param types the catalogue's resource types, which decide the commodity a resource joins
   * @param context the run
   * @return the recipe lines whose material or item the run resolved
   */
  public int reconcile(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kResourceTypes types,
      @NotNull P4kImportContext context) {
    Function<Blueprint, String> wikiKey =
        context.keys(P4kKind.BLUEPRINT, P4kRowKey.CLASS_NAME, Blueprint::getScwikiKey);
    List<Blueprint> rows = blueprintRepository.findAll();
    P4kRowIndex<Blueprint> stored =
        new P4kRowIndex<>(
            rows,
            context.p4kUuids(P4kKind.BLUEPRINT),
            Blueprint::getScwikiUuid,
            wikiKey,
            _ -> null);
    P4kRowMatcher<Blueprint> matcher =
        new P4kRowMatcher<>(
            P4kKind.BLUEPRINT,
            stored::byP4kUuid,
            stored::byWikiUuid,
            Blueprint::getScwikiUuid,
            "scwiki_uuid",
            key -> ofKey(stored, wikiKey, key),
            _ -> List.of(),
            _ -> false);
    P4kRecipeLinks links =
        new P4kRecipeLinks(
            context,
            P4kCommodityJoin.of(catalogue, types),
            materialRepository,
            reviewCaseRepository);
    Map<UUID, P4kKeyedRow> items = context.stampedRows(P4kKind.ITEM);
    List<P4kCoveredBlueprints.Listed> listed =
        catalogue.blueprints().stream()
            .map(blueprint -> {
              UUID produced = P4kGuids.parse(blueprint.producedItemGuid().value());
              P4kSourced<GameItem> covering = context.coveringItem(produced);
              return new P4kCoveredBlueprints.Listed(
                  blueprint,
                  new P4kBlueprintRecipeReader(blueprint, catalogue.crafting(), links, context),
                  covering == null ? producedItem(produced, items, context) : null,
                  covering,
                  storedRow(blueprint, stored, wikiKey));
            })
            .toList();
    P4kCoveredBlueprints covered = P4kCoveredBlueprints.of(listed, kept(rows, catalogue));
    int resolved = 0;
    for (P4kCoveredBlueprints.Listed entry : listed) {
      P4kBlueprintDto blueprint = entry.blueprint();
      P4kCoveredBlueprints.Outcome outcome = covered.outcome(blueprint);
      if (outcome != null && !outcome.rivals().isEmpty()) {
        context
            .getReport()
            .blueprintConflict(
                blueprint, nameOf(outcome.covering().value(), context), outcome.rivals());
      }
      P4kRowMatcher.Match<Blueprint> match =
          matcher.match(blueprint, blueprint.key(), null, true, context);
      if (match instanceof P4kRowMatcher.Matched<Blueprint>(Blueprint row, UUID guid)) {
        P4kBlueprintValues values = values(entry, outcome, context);
        boolean changed = enrich(row, blueprint, values, context);
        context.getReport().matched(P4kKind.BLUEPRINT, changed);
        if (context.isApply()) {
          values.attestOn(row, blueprint);
        }
        context.stamp(P4kKind.BLUEPRINT, blueprint, row, guid);
        stored.add(row);
        resolved +=
            values.recipe() == null
                ? resolveWikiIngredients(row, context)
                : values.recipe().resolvedLines();
      } else if (match instanceof P4kRowMatcher.Unmatched<Blueprint>(UUID guid)) {
        if (guid != null
            && context.isCreateItemsAndShips()
            && outcome != null
            && outcome.isDuplicate()) {
          context.getReport().covered(P4kKind.BLUEPRINT, blueprint);
        } else {
          resolved += unmatched(blueprint, guid, values(entry, outcome, context), stored, context);
        }
      }
    }
    return resolved;
  }

  /**
   * Finds the stored blueprint a record matches, without claiming it: by P4K GUID, SC Wiki UUID,
   * else the only row of its key.
   *
   * @param blueprint the record
   * @param stored the blueprint rows of the run
   * @param wikiKey reads the SC Wiki key a blueprint holds within the run
   * @return the row, or {@code null}
   */
  @Nullable
  private static Blueprint storedRow(
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kRowIndex<Blueprint> stored,
      @NotNull Function<Blueprint, String> wikiKey) {
    UUID guid = blueprint.parsedGuid();
    if (guid == null) {
      return null;
    }
    List<Blueprint> sameKey =
        blueprint.key() == null ? List.of() : ofKey(stored, wikiKey, blueprint.key());
    return stored
        .byP4kUuid(guid)
        .or(() -> stored.byWikiUuid(guid))
        .orElse(sameKey.size() == 1 ? sameKey.getFirst() : null);
  }

  /**
   * Returns the active blueprints this run does not retire: a complete catalogue retires those
   * whose P4K GUID it no longer lists.
   *
   * @param rows the stored blueprints
   * @param catalogue the catalogue
   * @return the blueprints that stay
   */
  @NotNull
  private static List<Blueprint> kept(
      @NotNull List<Blueprint> rows, @NotNull P4kCatalogue catalogue) {
    boolean complete = catalogue.head().isComplete(P4kKind.BLUEPRINT);
    Set<UUID> guids =
        catalogue.blueprints().stream()
            .map(P4kBlueprintDto::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    return rows.stream()
        .filter(row ->
            row.getScwikiDeletedAt() == null
                && row.getP4kDeletedAt() == null
                && row.getP4kHiddenAt() == null)
        .filter(row -> !complete || row.getP4kUuid() == null || guids.contains(row.getP4kUuid()))
        .toList();
  }

  /**
   * Returns the name an item holds within the run.
   *
   * @param item the item, or {@code null}
   * @param context the run
   * @return the name, or {@code null}
   */
  @Nullable
  private static String nameOf(@Nullable GameItem item, @NotNull P4kImportContext context) {
    return item == null ? null : context.key(P4kKind.ITEM, item, P4kRowKey.NAME, GameItem::getName);
  }

  /**
   * Finds the blueprints whose SC Wiki key equals a key exactly; several are a GUID conflict the
   * matcher holds for review (REQ-P4K-007).
   *
   * @param stored the blueprint rows of the run
   * @param wikiKey reads the SC Wiki key a blueprint holds within the run
   * @param key the record's key
   * @return every blueprint of that key
   */
  @NotNull
  private static List<Blueprint> ofKey(
      @NotNull P4kRowIndex<Blueprint> stored,
      @NotNull Function<Blueprint, String> wikiKey,
      @NotNull String key) {
    return stored.byClassName(key).stream().filter(row -> key.equals(wikiKey.apply(row))).toList();
  }

  /**
   * Reads the values the P4K leads on one blueprint; one of a covered item leads the covering item
   * only when it is linked to it, and otherwise leaves the stored one.
   *
   * @param entry the listed blueprint
   * @param outcome what becomes of a blueprint of a covered item, {@code null} for any other
   * @param context the run
   * @return the values
   */
  @NotNull
  private P4kBlueprintValues values(
      @NotNull P4kCoveredBlueprints.Listed entry,
      @Nullable P4kCoveredBlueprints.Outcome outcome,
      @NotNull P4kImportContext context) {
    P4kBlueprintDto blueprint = entry.blueprint();
    P4kBlueprintRecipeReader reader = entry.reader();
    P4kSourced<GameItem> covering =
        outcome != null && outcome.linked() ? outcome.covering() : P4kSourced.absent();
    GameItem producedItem = outcome == null ? entry.item() : covering.value();
    P4kValueOrigin guidOrigin = blueprint.producedItemGuid().origin();
    return new P4kBlueprintValues(
        producedItem,
        outcome == null ? guidOrigin : guidOrigin.and(covering.origin()),
        P4kGuids.parse(blueprint.producedItemGuid().value()),
        nameOf(producedItem, context),
        context.blueprintCategory(blueprint.categoryGuid().value()),
        blueprint.craftTimeSeconds().value(),
        blueprint.defaultAvailable().value(),
        reader.process(),
        reader.recipe(),
        reader.recipeOrigin(),
        reader.returns(),
        reader.returnsOrigin());
  }

  /**
   * Writes the led values onto a matched blueprint, reporting each change.
   *
   * @param row the blueprint
   * @param blueprint the record
   * @param values the P4K's values
   * @param context the run
   * @return whether a field changes
   */
  private boolean enrich(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kBlueprintValues values,
      @NotNull P4kImportContext context) {
    P4kRowWriter writer = new P4kRowWriter(context, P4kKind.BLUEPRINT, blueprint);
    writer.fillKey(
        P4kRowKey.CLASS_NAME,
        P4kBlueprintValues.SCWIKI_KEY,
        row,
        Blueprint::getScwikiKey,
        blueprint.key(),
        row::setScwikiKey);
    writer.lead(
        P4kBlueprintValues.OUTPUT_ITEM,
        row.getOutputItem(),
        values.producedItem(),
        row::setOutputItem,
        GameItem::getName);
    String formerName = row.getOutputName();
    writer.lead(
        P4kBlueprintValues.OUTPUT_NAME, formerName, values.outputName(), row::setOutputName);
    if (context.isApply()) {
      row.keepFormerName(formerName, nameNormalizer);
    }
    writer.lead(
        P4kBlueprintValues.PRODUCED_ITEM_GUID,
        row.getProducedItemGuid(),
        values.producedItemGuid(),
        row::setProducedItemGuid);
    writer.lead(
        P4kBlueprintValues.CATEGORY,
        row.getCategory(),
        values.category(),
        row::setCategory,
        BlueprintCategory::displayName);
    writer.lead(
        P4kBlueprintValues.CRAFT_TIME,
        row.getCraftTimeSeconds(),
        values.craftTimeSeconds(),
        row::setCraftTimeSeconds);
    writer.lead(
        P4kBlueprintValues.DEFAULT_AVAILABLE,
        row.getIsAvailableByDefault(),
        values.defaultAvailable(),
        row::setIsAvailableByDefault);
    P4kDismantleProcessDto dismantle = values.dismantle();
    writer.lead(
        P4kBlueprintValues.DISMANTLE_TIME,
        row.getDismantleTimeSeconds(),
        dismantle == null ? null : dismantle.timeSeconds().value(),
        row::setDismantleTimeSeconds);
    writer.lead(
        P4kBlueprintValues.DISMANTLE_EFFICIENCY,
        row.getDismantleEfficiency(),
        dismantle == null ? null : dismantle.efficiency().value(),
        row::setDismantleEfficiency);
    if (context.isApply()) {
      values.mirrorOn(row);
    }
    boolean changed = writer.isChanged();
    changed |= writeRecipe(row, blueprint, values.recipe(), context);
    changed |= writeReturns(row, blueprint, values.returns(), context);
    return changed;
  }

  /**
   * Replaces a stored recipe that differs from the P4K's, reporting it; an APPLY gives a matching
   * recipe whose positions differ the P4K's positions in place, unreported.
   *
   * @param row the blueprint
   * @param blueprint the record
   * @param recipe the P4K's recipe, or {@code null} to keep the stored one
   * @param context the run
   * @return whether the recipe changes
   */
  private static boolean writeRecipe(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintDto blueprint,
      @Nullable P4kBlueprintRecipe recipe,
      @NotNull P4kImportContext context) {
    if (recipe == null) {
      return false;
    }
    P4kBlueprintRecipe stored = P4kBlueprintRecipe.stored(row);
    if (stored != null && recipe.matches(stored)) {
      if (context.isApply() && !recipe.positionsMatch(stored)) {
        recipe.writePositionsTo(row);
      }
      return false;
    }
    context
        .getReport()
        .changed(
            P4kKind.BLUEPRINT,
            blueprint,
            P4kBlueprintValues.RECIPE,
            stored == null ? null : stored.summary(),
            recipe.summary());
    if (context.isApply()) {
      recipe.writeTo(row);
    }
    return true;
  }

  /**
   * Replaces stored dismantle returns that differ from the P4K's, reporting them.
   *
   * @param row the blueprint
   * @param blueprint the record
   * @param returns the P4K's returns, or {@code null} to keep the stored ones
   * @param context the run
   * @return whether the returns change
   */
  private static boolean writeReturns(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintDto blueprint,
      @Nullable List<P4kBlueprintRecipe.Return> returns,
      @NotNull P4kImportContext context) {
    if (returns == null) {
      return false;
    }
    List<P4kBlueprintRecipe.Return> stored = P4kBlueprintRecipe.storedReturns(row);
    if (returns.equals(stored)) {
      return false;
    }
    context
        .getReport()
        .changed(
            P4kKind.BLUEPRINT,
            blueprint,
            P4kBlueprintValues.RETURNS,
            String.valueOf(stored.size()),
            String.valueOf(returns.size()));
    if (context.isApply()) {
      P4kBlueprintRecipe.writeReturns(row, returns);
    }
    return true;
  }

  /**
   * Creates an unmatched blueprint when the run's seeding box is ticked and its produced item
   * exists or the run creates it (REQ-P4K-028), else reports it unmatched.
   *
   * @param blueprint the record
   * @param guid the record's GUID, or {@code null}
   * @param values the P4K's values
   * @param stored the blueprint rows of the run, extended by the created one
   * @param context the run
   * @return the recipe lines of the created blueprint whose material or item resolved
   */
  private int unmatched(
      @NotNull P4kBlueprintDto blueprint,
      @Nullable UUID guid,
      @NotNull P4kBlueprintValues values,
      @NotNull P4kRowIndex<Blueprint> stored,
      @NotNull P4kImportContext context) {
    UUID producedGuid = values.producedItemGuid();
    boolean producible =
        values.producedItem() != null
            || (producedGuid != null && context.getReport().isAdded(P4kKind.ITEM, producedGuid));
    if (guid == null || !context.isCreateItemsAndShips() || !producible) {
      context.getReport().unmatched(P4kKind.BLUEPRINT, blueprint);
      return 0;
    }
    if (context.isApply()) {
      Blueprint row = new Blueprint();
      row.setScwikiKey(blueprint.key());
      row.setOutputItem(values.producedItem());
      row.setOutputName(values.outputName());
      row.setProducedItemGuid(producedGuid);
      row.setCategory(values.category());
      row.setCraftTimeSeconds(values.craftTimeSeconds());
      row.setIsAvailableByDefault(Boolean.TRUE.equals(values.defaultAvailable()));
      if (values.dismantle() != null) {
        row.setDismantleTimeSeconds(values.dismantle().timeSeconds().value());
        row.setDismantleEfficiency(values.dismantle().efficiency().value());
      }
      values.mirrorOn(row);
      if (values.recipe() != null) {
        values.recipe().writeTo(row);
      }
      if (values.returns() != null) {
        P4kBlueprintRecipe.writeReturns(row, values.returns());
      }
      values.attestOn(row, blueprint);
      context.stamp(P4kKind.BLUEPRINT, blueprint, row, guid);
      stored.add(blueprintRepository.save(row));
    }
    context.getReport().added(P4kKind.BLUEPRINT, blueprint);
    return values.recipe() == null ? 0 : values.recipe().resolvedLines();
  }

  /**
   * Finds the item a blueprint produces: the item the run matched or created, else the stored item
   * of that P4K GUID or SC Wiki UUID.
   *
   * @param guid the produced item's GUID, or {@code null}
   * @param items the items the run matched or created, by GUID
   * @param context the run
   * @return the item, or {@code null}
   */
  @Nullable
  private static GameItem producedItem(
      @Nullable UUID guid,
      @NotNull Map<UUID, P4kKeyedRow> items,
      @NotNull P4kImportContext context) {
    if (guid == null) {
      return null;
    }
    if (items.get(guid) instanceof GameItem item) {
      return item;
    }
    P4kRowIndex<GameItem> rows = context.itemRows();
    return rows.byP4kUuid(guid).or(() -> rows.byWikiUuid(guid)).orElse(null);
  }

  /**
   * Links the ingredient lines of a recipe the Wiki wrote that hold a SC Wiki UUID but no material
   * or item yet; a recipe the P4K wrote resolves its lines itself.
   *
   * @param blueprint the matched blueprint
   * @param context the run; a preview only counts the links
   * @return the lines resolved, or in a preview resolvable
   */
  private static int resolveWikiIngredients(
      @NotNull Blueprint blueprint, @NotNull P4kImportContext context) {
    boolean apply = context.isApply();
    int resolved = 0;
    for (BlueprintIngredient ingredient : blueprint.getIngredients()) {
      if (ingredient.getKind() == BlueprintIngredientKind.RESOURCE
          && ingredient.getMaterial() == null
          && ingredient.getWikiResourceUuid() != null) {
        Material material =
            context.commodityRows().byWikiUuid(ingredient.getWikiResourceUuid()).orElse(null);
        if (material != null) {
          if (apply) {
            ingredient.setMaterial(material);
          }
          resolved++;
        }
      } else if (ingredient.getKind() == BlueprintIngredientKind.ITEM
          && ingredient.getGameItem() == null
          && ingredient.getWikiItemUuid() != null) {
        GameItem item = context.itemRows().byWikiUuid(ingredient.getWikiItemUuid()).orElse(null);
        if (item != null) {
          if (apply) {
            ingredient.setGameItem(item);
          }
          resolved++;
        }
      }
    }
    return resolved;
  }
}
