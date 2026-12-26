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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingGlobalDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingReferences;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDismantleProcessDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameplayPropertyDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the blueprints, the blueprint categories and the crafting records the blueprints refer to.
 * A blueprint is {@code definitions.blueprints} joined by record index with {@code
 * projections.blueprintPresentation} and its {@code configurations.blueprintTiers}; {@link
 * P4kReducedCostTree} rebuilds a tier's costs.
 */
final class P4kReducedBlueprints {

  /** The blueprint records. */
  static final String BLUEPRINTS = "definitions.blueprints";

  /** The presented blueprint fields. */
  static final String PRESENTATION = "projections.blueprintPresentation";

  /** The tiers of the blueprints. */
  static final String TIERS = "configurations.blueprintTiers";

  /** The blueprint categories. */
  static final String CATEGORIES = "definitions.blueprintCategories";

  /** The stats a blueprint modifier names. */
  static final String PROPERTIES = "definitions.gameplayProperties";

  /** The dismantle processes. */
  static final String PROCESSES = "definitions.dismantleProcesses";

  /** The crafting globals. */
  static final String GLOBAL = "configurations.craftingGlobal";

  /** The datasets this part reads. */
  static final Set<String> PATHS =
      Set.of(BLUEPRINTS, PRESENTATION, TIERS, CATEGORIES, PROPERTIES, PROCESSES, GLOBAL);

  /** The field holding a record's GUID. */
  private static final String GUID = "guid";

  /** The field holding a record's name. */
  private static final String CLASS_NAME = "className";

  /** The field holding a record's path. */
  private static final String RECORD_PATH = "recordPath";

  /** The field of a presentation or tier row naming its blueprint. */
  private static final String BLUEPRINT = "blueprint";

  /** The field holding a record index. */
  private static final String RECORD_INDEX = "recordIndex";

  private final List<Identity> blueprints = new ArrayList<>();
  private final Set<Long> numbers = new HashSet<>();

  /** The record numbers several blueprints state, which name none of them. */
  private final Set<Long> repeated = new HashSet<>();

  private final Map<Long, JsonNode> presentations = new HashMap<>();
  private final Map<Long, List<ReadTier>> tiers = new HashMap<>();
  private final List<Function<P4kReducedTexts, P4kBlueprintCategoryDto>> categories =
      new ArrayList<>();
  private final List<Function<P4kReducedTexts, P4kGameplayPropertyDto>> properties =
      new ArrayList<>();
  private final List<P4kDismantleProcessDto> processes = new ArrayList<>();
  @Nullable private P4kCraftingGlobalDto global;

  /**
   * The identity of one blueprint record.
   *
   * @param recordIndex the record index the presentation and the tiers name
   * @param guid the GUID
   * @param className the record name
   * @param recordPath the record path
   * @param origin the strictest origin of the GUID, the record name and the record path
   */
  private record Identity(
      @Nullable Long recordIndex,
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kValueOrigin origin) {}

  /**
   * One tier as read, with the resource each of its costs names by position.
   *
   * @param tierIndex the tier's index, {@code null} for one that is missing or cannot be read
   * @param tier the tier
   * @param resources the resource GUID of each cost, absent for one of no resource, by its position
   */
  private record ReadTier(
      @Nullable Long tierIndex,
      @NotNull P4kBlueprintDto.Tier tier,
      @NotNull Map<JsonNode, P4kSourced<String>> resources) {}

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case BLUEPRINTS -> {
        Long number = P4kReducedCells.whole(row.get(RECORD_INDEX));
        if (number != null && !numbers.add(number)) {
          repeated.add(number);
        }
        blueprints.add(
            new Identity(
                number,
                P4kReducedCells.text(row.get(GUID)),
                P4kReducedCells.text(row.get(CLASS_NAME)),
                P4kReducedCells.text(row.get(RECORD_PATH)),
                P4kReducedCells.identityOrigin(row)));
      }
      case PRESENTATION -> {
        Long index = blueprintIndex(row);
        if (index != null) {
          presentations.putIfAbsent(index, row);
        }
      }
      case TIERS -> {
        Long index = blueprintIndex(row);
        if (index != null) {
          tiers.computeIfAbsent(index, _ -> new ArrayList<>()).add(tier(row));
        }
      }
      case CATEGORIES -> categories.add(category(row));
      case PROPERTIES -> properties.add(property(row));
      case PROCESSES -> processes.add(process(row));
      case GLOBAL -> {
        if (global == null) {
          global =
              new P4kCraftingGlobalDto(
                  row.isObject()
                      ? P4kReducedLists.links(row.path("dismantleBlacklistResources"))
                      : P4kSourced.missing(P4kGap.UNREADABLE));
        }
      }
      default -> throw new IllegalArgumentException("Not a blueprint dataset: " + path);
    }
  }

  /**
   * Builds the blueprints in the order of {@code definitions.blueprints}.
   *
   * @param texts the text tables
   * @param complete whether the catalogue lists every blueprint row
   * @return the blueprints
   */
  @NotNull
  List<P4kBlueprintDto> blueprints(@NotNull P4kReducedTexts texts, boolean complete) {
    List<P4kBlueprintDto> out = new ArrayList<>(blueprints.size());
    for (Identity blueprint : blueprints) {
      Long number = repeated.contains(blueprint.recordIndex()) ? null : blueprint.recordIndex();
      List<ReadTier> read =
          number == null
              ? List.of()
              : tiers.getOrDefault(number, List.of()).stream()
                  .sorted(
                      Comparator.comparing(
                          ReadTier::tierIndex, Comparator.nullsFirst(Comparator.naturalOrder())))
                  .toList();
      JsonNode presentation =
          P4kReducedCells.value(number == null ? null : presentations.get(number));
      boolean ordered = isOrdered(read);
      List<P4kBlueprintDto.Tier> blueprintTiers =
          read.stream()
              .map(ReadTier::tier)
              .map(tier -> ordered ? tier : P4kReducedCostTree.withoutPlace(tier))
              .toList();
      out.add(
          new P4kBlueprintDto(
              blueprint.guid(),
              blueprint.className(),
              blueprint.recordPath(),
              blueprint.origin(),
              blueprint.className(),
              texts.resolve(P4kReducedCells.sourcedText(presentation.get("name"))),
              P4kReducedCells.sourcedLink(presentation.get("category")),
              P4kReducedCells.sourcedLink(presentation.get("producedItem")),
              blueprintTiers.isEmpty()
                  ? P4kSourced.missing(complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN)
                  : blueprintTiers.getFirst().craftTimeSeconds(),
              ingredients(presentation, read),
              blueprintTiers,
              P4kReducedCells.sourcedBool(presentation.get("defaultAvailable")),
              dismantle(presentation.get("dismantle"))));
    }
    return out;
  }

  /**
   * Whether the tiers of a blueprint are known by their place in its list.
   *
   * @param tiers the tiers, sorted by their index
   * @return {@code true} when each states its place as its index, and for an only tier whose index
   *     cannot be read
   */
  private static boolean isOrdered(@NotNull List<ReadTier> tiers) {
    return (tiers.size() == 1 && tiers.getFirst().tierIndex() == null)
        || IntStream.range(0, tiers.size())
            .allMatch(place -> Long.valueOf(place).equals(tiers.get(place).tierIndex()));
  }

  /**
   * Reads the dismantle link of a blueprint.
   *
   * @param cell the cell of the link, or {@code null}
   * @return the link
   */
  @NotNull
  private static P4kSourced<P4kBlueprintDto.Dismantle> dismantle(@Nullable JsonNode cell) {
    if (cell == null || !P4kReducedCells.value(cell).isObject()) {
      return P4kSourced.missing(P4kReducedCells.gap(cell));
    }
    P4kReducedEntry link = P4kReducedEntry.of(cell);
    P4kBlueprintDto.Dismantle dismantle =
        new P4kBlueprintDto.Dismantle(link.text("processGuid"), link.integer("tier"));
    P4kGap gap = P4kReducedCells.unreadable(cell, "").isEmpty() ? link.gap() : P4kGap.UNREADABLE;
    return gap == null
        ? new P4kSourced<>(dismantle, P4kReducedCells.origin(cell))
        : P4kSourced.missing(gap);
  }

  /**
   * Builds the blueprint categories in catalogue order.
   *
   * @param texts the text tables
   * @return the categories
   */
  @NotNull
  List<P4kBlueprintCategoryDto> categories(@NotNull P4kReducedTexts texts) {
    return categories.stream().map(category -> category.apply(texts)).toList();
  }

  /**
   * Builds the crafting records the blueprints refer to.
   *
   * @param texts the text tables
   * @return the gameplay properties, the dismantle processes and the crafting globals
   */
  @NotNull
  P4kCraftingReferences references(@NotNull P4kReducedTexts texts) {
    return P4kCraftingReferences.of(
        properties.stream().map(property -> property.apply(texts)).toList(),
        List.copyOf(processes),
        global);
  }

  /**
   * Reads the ingredients of a blueprint: the resource each listed cost position names, looked up
   * in the last tier of the position's tier index.
   *
   * @param presentation the presentation row
   * @param read the blueprint's tiers
   * @return the ingredients in stored order
   */
  @NotNull
  private static P4kSourced<List<P4kBlueprintDto.Ingredient>> ingredients(
      @NotNull JsonNode presentation, @NotNull List<ReadTier> read) {
    Map<Long, ReadTier> byIndex = new HashMap<>();
    read.forEach(tier -> byIndex.put(tier.tierIndex(), tier));
    return P4kReducedEntry.readList(
        presentation.get("ingredients"),
        entry -> new P4kBlueprintDto.Ingredient(entry.own(cell -> resource(cell, byIndex))));
  }

  /**
   * Reads the resource an ingredient names through the cost at its position.
   *
   * @param ingredient the cell of the ingredient
   * @param tiers the blueprint's tiers by their index
   * @return the resource GUID, absent for a cost of no resource; {@link P4kGap#UNREADABLE} for an
   *     empty entry and while a tier's index is not known, {@link P4kGap#UNKNOWN} when no tier has
   *     a cost at the position
   */
  @NotNull
  private static P4kSourced<String> resource(
      @NotNull JsonNode ingredient, @NotNull Map<Long, ReadTier> tiers) {
    if (!P4kReducedCells.value(ingredient).isObject()) {
      return P4kSourced.missing(
          ingredient.isNull() ? P4kGap.UNREADABLE : P4kReducedCells.gap(ingredient));
    }
    JsonNode cost = P4kReducedCells.child(ingredient, "cost");
    JsonNode position = P4kReducedCells.value(cost);
    if (!position.isObject()) {
      return P4kSourced.missing(P4kReducedCells.gap(cost));
    }
    ReadTier tier = tiers.get(P4kReducedCells.whole(position.get("tierIndex")));
    P4kSourced<String> resource = tier == null ? null : tier.resources().get(position);
    if (resource != null) {
      return resource;
    }
    return P4kSourced.missing(
        P4kReducedCostTree.isUnreadPlace(position) || (tier == null && tiers.containsKey(null))
            ? P4kGap.UNREADABLE
            : P4kGap.UNKNOWN);
  }

  /**
   * Reads one tier row with the resource each of its costs names.
   *
   * @param row the {@code configurations.blueprintTiers} row
   * @return the tier
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the cost tree expands to more nodes than {@link P4kReducedGraphWalk} allows
   */
  @NotNull
  private static ReadTier tier(@NotNull JsonNode row) {
    Map<JsonNode, P4kSourced<String>> resources = new HashMap<>();
    for (JsonNode cost : P4kReducedCells.list(row.get(P4kReducedCostTree.COSTS))) {
      resources.put(
          P4kReducedCells.value(cost.get("position")),
          P4kReducedCostTree.resource(cost.get("meaning")));
    }
    return new ReadTier(
        P4kReducedCells.whole(row.get("tierIndex")), P4kReducedCostTree.tier(row), resources);
  }

  /**
   * Reads a blueprint category row, its name resolved later.
   *
   * @param row the row
   * @return the category once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kBlueprintCategoryDto> category(
      @NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get(GUID));
    String className = P4kReducedCells.text(row.get(CLASS_NAME));
    String recordPath = P4kReducedCells.text(row.get(RECORD_PATH));
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get("name"));
    return texts ->
        new P4kBlueprintCategoryDto(
            guid, className, recordPath, identityOrigin, texts.resolve(nameId));
  }

  /**
   * Reads a gameplay property row, its name resolved later.
   *
   * @param row the row
   * @return the property once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kGameplayPropertyDto> property(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get(GUID));
    String className = P4kReducedCells.text(row.get(CLASS_NAME));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get("propertyName"));
    return texts -> new P4kGameplayPropertyDto(guid, className, texts.resolve(nameId));
  }

  /**
   * Reads a dismantle process row.
   *
   * @param row the row
   * @return the process
   */
  @NotNull
  private static P4kDismantleProcessDto process(@NotNull JsonNode row) {
    return new P4kDismantleProcessDto(
        P4kReducedCells.text(row.get(GUID)),
        processValue(row, "efficiency", P4kReducedCells::sourcedNumber),
        processValue(row, "timeSeconds", P4kReducedCells::sourcedInteger));
  }

  @NotNull
  private static <T> P4kSourced<T> processValue(
      @NotNull JsonNode row,
      @NotNull String name,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return P4kReducedCells.sourcedIn(
        row.get(BLUEPRINT),
        "processSpecificData",
        data -> P4kReducedCells.sourcedIn(data, name, reader));
  }

  /**
   * Reads the record index of the blueprint a presentation or tier row belongs to.
   *
   * @param row the row
   * @return the index, or {@code null}
   */
  @Nullable
  static Long blueprintIndex(@NotNull JsonNode row) {
    return P4kReducedCells.whole(P4kReducedCells.value(row.get(BLUEPRINT)).get(RECORD_INDEX));
  }
}
