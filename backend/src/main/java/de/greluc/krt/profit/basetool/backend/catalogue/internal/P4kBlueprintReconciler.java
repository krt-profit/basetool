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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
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

  /** The catalogue field naming the resources a blueprint takes. */
  private static final String INGREDIENTS = "ingredients";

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
            P4kCommodityJoin.of(
                catalogue,
                types,
                guid -> context.commodityRows().byP4kUuid(guid).orElse(null),
                context.getRows()),
            materialRepository,
            reviewCaseRepository);
    Map<UUID, P4kKeyedRow> items = context.stampedRows(P4kKind.ITEM);
    Set<Blueprint> kept = kept(rows, catalogue, context);
    List<P4kPlacedBlueprint> placed =
        catalogue.blueprints().stream()
            .map(blueprint ->
                new P4kPlacedBlueprint(
                    blueprint,
                    P4kGuids.parse(blueprint.producedItemGuid().value()),
                    place(blueprint, stored, wikiKey, context)))
            .toList();
    Map<UUID, Set<GameItem>> linkedItems = P4kPlacedBlueprint.linkedItems(placed, kept);
    List<P4kCoveredBlueprints.Listed> listed =
        placed.stream()
            .map(one -> {
              UUID produced = one.produced();
              P4kSourced<GameItem> covering =
                  context
                      .coveringItems(produced)
                      .pick(
                          one.place().links(kept),
                          linkedItems.getOrDefault(produced, Set.of()),
                          context.getRows()::isHidden);
              return new P4kCoveredBlueprints.Listed(
                  one.blueprint(),
                  new P4kBlueprintRecipeReader(
                      one.blueprint(), catalogue.crafting(), links, context),
                  covering == null ? producedItem(produced, items, context) : null,
                  covering,
                  one.place());
            })
            .toList();
    P4kCoveredBlueprints covered = P4kCoveredBlueprints.of(listed, kept);
    int resolved = 0;
    for (P4kCoveredBlueprints.Listed entry : listed) {
      P4kBlueprintDto blueprint = entry.blueprint();
      P4kImportReport report = context.getReport();
      report.ifUnreadable(P4kKind.BLUEPRINT, blueprint, P4kReportColumns.NAME, blueprint.name());
      report.ifUnreadable(P4kKind.BLUEPRINT, blueprint, INGREDIENTS, blueprint.ingredients());
      P4kCoveredBlueprints.Outcome outcome = covered.outcome(blueprint);
      if (outcome != null && !outcome.rivals().isEmpty()) {
        report.blueprintConflict(
            blueprint, nameOf(outcome.covering().value(), context), outcome.rivals());
      }
      P4kRowMatcher.Match<Blueprint> match =
          matcher.match(blueprint, blueprint.key(), null, true, context);
      if (match instanceof P4kRowMatcher.Matched<Blueprint>(Blueprint row, UUID guid)) {
        P4kBlueprintValues values = values(entry, outcome, context);
        boolean changed = enrich(row, blueprint, values, context);
        context.getReport().matched(P4kKind.BLUEPRINT, changed);
        if (outcome != null && outcome.isDuplicate()) {
          context.getReport().covered(P4kKind.BLUEPRINT, blueprint);
        }
        if (context.isApply()) {
          values.attestOn(row, blueprint);
        }
        context.stamp(P4kKind.BLUEPRINT, blueprint, row, guid);
        stored.add(row);
        P4kBlueprintRecipe recipe = values.recipe().value();
        resolved += recipe == null ? resolveWikiIngredients(row, context) : recipe.resolvedLines();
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
   * Foresees, without claiming a row, what the matcher finds for a record: the stored blueprint of
   * its P4K GUID or SC Wiki UUID, else the only one of its key. A row that holds another GUID,
   * several rows of the key and a key several records state hold the record for review.
   *
   * @param blueprint the record
   * @param stored the blueprint rows of the run
   * @param wikiKey reads the SC Wiki key a blueprint holds within the run
   * @param context the run
   * @return the record's place among the stored blueprints
   */
  @NotNull
  private static P4kCoveredBlueprints.Place place(
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kRowIndex<Blueprint> stored,
      @NotNull Function<Blueprint, String> wikiKey,
      @NotNull P4kImportContext context) {
    UUID guid = blueprint.parsedGuid();
    if (guid == null) {
      return P4kCoveredBlueprints.Place.FREE;
    }
    Blueprint own = stored.byP4kUuid(guid).or(() -> stored.byWikiUuid(guid)).orElse(null);
    if (own != null) {
      return new P4kCoveredBlueprints.Place(List.of(own), isOfAnother(own, guid, context));
    }
    String key = blueprint.key();
    List<Blueprint> found = key == null ? List.of() : ofKey(stored, wikiKey, key);
    if (key == null || found.isEmpty()) {
      return P4kCoveredBlueprints.Place.FREE;
    }
    boolean held =
        found.size() > 1
            || context.isRepeatedClassName(P4kKind.BLUEPRINT, key)
            || found.stream().anyMatch(row -> isOfAnother(row, guid, context));
    return new P4kCoveredBlueprints.Place(found, held);
  }

  private static boolean isOfAnother(
      @NotNull Blueprint row, @NotNull UUID guid, @NotNull P4kImportContext context) {
    UUID held = context.p4kUuid(P4kKind.BLUEPRINT, row);
    return held != null && !held.equals(guid);
  }

  /**
   * Returns the active blueprints this run does not retire: the orphan sweep, unless it is held
   * back, retires those whose P4K GUID the catalogue does not list.
   *
   * @param rows the stored blueprints
   * @param catalogue the catalogue
   * @param context the run
   * @return the blueprints that stay
   */
  @NotNull
  private static Set<Blueprint> kept(
      @NotNull List<Blueprint> rows,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    Set<UUID> guids =
        catalogue.blueprints().stream()
            .map(P4kBlueprintDto::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    List<Blueprint> live = rows.stream().filter(row -> row.getP4kDeletedAt() == null).toList();
    Set<Blueprint> unlisted =
        live.stream()
            .filter(row -> row.getP4kUuid() != null && !guids.contains(row.getP4kUuid()))
            .collect(Collectors.toUnmodifiableSet());
    boolean swept =
        P4kSweepVerdict.of(P4kKind.BLUEPRINT, catalogue, unlisted.size(), context.getMassGuard())
            .sweeps();
    return live.stream()
        .filter(row -> row.getScwikiDeletedAt() == null && row.getP4kHiddenAt() == null)
        .filter(row -> !swept || !unlisted.contains(row))
        .collect(Collectors.toUnmodifiableSet());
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
    return item == null ? null : context.getRows().name(item);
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
        blueprint.producedItemGuid().map(P4kGuids::parse),
        nameOf(producedItem, context),
        blueprint.categoryGuid().resolve(context::blueprintCategory),
        blueprint.craftTimeSeconds(),
        blueprint.defaultAvailable(),
        reader.dismantleValue(P4kDismantleProcessDto::timeSeconds),
        reader.dismantleValue(P4kDismantleProcessDto::efficiency),
        reader.recipe(),
        reader.returns());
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
        itemLabel(row.getOutputItem(), values.producedItem(), context));
    String formerName = row.getOutputName();
    writer.lead(
        P4kBlueprintValues.OUTPUT_NAME, formerName, values.outputName(), row::setOutputName);
    if (context.isApply()) {
      row.keepFormerName(formerName, nameNormalizer);
    }
    leadValues(row, values, writer, context.getRows());
    if (context.isApply()) {
      values.mirrorOn(row);
    }
    boolean changed = writer.isChanged();
    changed |= writeRecipe(row, blueprint, values.recipe(), context);
    changed |= writeReturns(row, blueprint, values.returns(), context);
    return changed;
  }

  /**
   * Returns how the report names the item of a blueprint before and after the run: by name, with
   * the P4K GUID behind it when both share the name.
   *
   * @param stored the item the blueprint is linked to, or {@code null}
   * @param produced the item it produces, or {@code null}
   * @param context the run
   * @return names an item
   */
  @NotNull
  private static Function<GameItem, String> itemLabel(
      @Nullable GameItem stored, @Nullable GameItem produced, @NotNull P4kImportContext context) {
    boolean alike = Objects.equals(nameOf(stored, context), nameOf(produced, context));
    return item ->
        alike
            ? "%s (%s)".formatted(nameOf(item, context), context.p4kUuid(P4kKind.ITEM, item))
            : String.valueOf(nameOf(item, context));
  }

  /**
   * Writes the led values the catalogue states in cells of their own, reporting one it cannot read.
   *
   * @param row the blueprint
   * @param values the P4K's values
   * @param writer the blueprint's writer
   * @param rows what the linked rows hold within the run
   */
  private static void leadValues(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintValues values,
      @NotNull P4kRowWriter writer,
      @NotNull P4kRunRows rows) {
    writer.leadSourced(
        P4kBlueprintValues.PRODUCED_ITEM_GUID,
        row.getProducedItemGuid(),
        values.producedItemGuid(),
        row::setProducedItemGuid,
        String::valueOf);
    writer.leadSourced(
        P4kBlueprintValues.CATEGORY,
        row.getCategory(),
        values.category(),
        row::setCategory,
        rows::displayName);
    writer.leadSourced(
        P4kBlueprintValues.CRAFT_TIME,
        row.getCraftTimeSeconds(),
        values.craftTimeSeconds(),
        row::setCraftTimeSeconds,
        String::valueOf);
    writer.leadSourced(
        P4kBlueprintValues.DEFAULT_AVAILABLE,
        row.getIsAvailableByDefault(),
        values.defaultAvailable(),
        row::setIsAvailableByDefault,
        String::valueOf);
    writer.leadSourced(
        P4kBlueprintValues.DISMANTLE_TIME,
        row.getDismantleTimeSeconds(),
        values.dismantleTimeSeconds(),
        row::setDismantleTimeSeconds,
        String::valueOf);
    writer.leadSourced(
        P4kBlueprintValues.DISMANTLE_EFFICIENCY,
        row.getDismantleEfficiency(),
        values.dismantleEfficiency(),
        row::setDismantleEfficiency,
        String::valueOf);
  }

  /**
   * Replaces a stored recipe that differs from the P4K's, reporting it; an APPLY gives a matching
   * recipe whose positions differ the P4K's positions in place, unreported. A recipe the catalogue
   * does not give whole is reported and the stored one stays (REQ-P4K-003).
   *
   * @param row the blueprint
   * @param blueprint the record
   * @param stated the P4K's recipe
   * @param context the run
   * @return whether the recipe changes
   */
  private static boolean writeRecipe(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kSourced<P4kBlueprintRecipe> stated,
      @NotNull P4kImportContext context) {
    P4kBlueprintRecipe recipe = stated.value();
    if (recipe == null) {
      reportGap(blueprint, P4kBlueprintValues.RECIPE, stated, context);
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
   * Replaces stored dismantle returns that differ from the P4K's, reporting them; returns the
   * catalogue does not give whole are reported and the stored ones stay (REQ-P4K-003).
   *
   * @param row the blueprint
   * @param blueprint the record
   * @param stated the P4K's returns
   * @param context the run
   * @return whether the returns change
   */
  private static boolean writeReturns(
      @NotNull Blueprint row,
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kSourced<List<P4kBlueprintRecipe.Return>> stated,
      @NotNull P4kImportContext context) {
    List<P4kBlueprintRecipe.Return> returns = stated.value();
    if (returns == null) {
      reportGap(blueprint, P4kBlueprintValues.RETURNS, stated, context);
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

  private static void reportGap(
      @NotNull P4kBlueprintDto blueprint,
      @NotNull String column,
      @NotNull P4kSourced<?> stated,
      @NotNull P4kImportContext context) {
    if (stated.gap() == P4kGap.UNREADABLE) {
      context.getReport().unreadable(P4kKind.BLUEPRINT, blueprint, column);
    }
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
    UUID producedGuid = values.producedItemGuid().value();
    boolean producible =
        values.producedItem() != null
            || (producedGuid != null && context.getReport().isAdded(P4kKind.ITEM, producedGuid));
    if (guid == null || !context.isCreateItemsAndShips() || !producible) {
      context.getReport().unmatched(P4kKind.BLUEPRINT, blueprint);
      return 0;
    }
    Blueprint row = newRow(blueprint, values);
    if (!P4kNewRows.admit(P4kKind.BLUEPRINT, blueprint, row, context)) {
      context.getReport().unmatched(P4kKind.BLUEPRINT, blueprint);
      return 0;
    }
    if (context.isApply()) {
      values.attestOn(row, blueprint);
    }
    context.stamp(P4kKind.BLUEPRINT, blueprint, row, guid);
    stored.add(context.isApply() ? blueprintRepository.save(row) : row);
    context.getReport().added(P4kKind.BLUEPRINT, blueprint);
    values
        .unreadable()
        .forEach(column -> context.getReport().unreadable(P4kKind.BLUEPRINT, blueprint, column));
    P4kBlueprintRecipe recipe = values.recipe().value();
    return recipe == null ? 0 : recipe.resolvedLines();
  }

  /**
   * Builds the row of a blueprint the run creates.
   *
   * @param blueprint the record
   * @param values the P4K's values
   * @return the unsaved row with its recipe and dismantle returns
   */
  @NotNull
  private static Blueprint newRow(
      @NotNull P4kBlueprintDto blueprint, @NotNull P4kBlueprintValues values) {
    Blueprint row = new Blueprint();
    row.setScwikiKey(blueprint.key());
    row.setOutputItem(values.producedItem());
    row.setOutputName(values.outputName());
    row.setProducedItemGuid(values.producedItemGuid().value());
    row.setCategory(values.category().value());
    row.setCraftTimeSeconds(values.craftTimeSeconds().value());
    row.setIsAvailableByDefault(Boolean.TRUE.equals(values.defaultAvailable().value()));
    row.setDismantleTimeSeconds(values.dismantleTimeSeconds().value());
    row.setDismantleEfficiency(values.dismantleEfficiency().value());
    values.mirrorOn(row);
    P4kBlueprintRecipe recipe = values.recipe().value();
    if (recipe != null) {
      recipe.writeTo(row);
    }
    List<P4kBlueprintRecipe.Return> returns = values.returns().value();
    if (returns != null) {
      P4kBlueprintRecipe.writeReturns(row, returns);
    }
    return row;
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
