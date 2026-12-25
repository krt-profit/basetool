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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the blueprints, the blueprint categories and the crafting records the blueprints refer to.
 * A blueprint is {@code definitions.blueprints} joined by record index with {@code
 * projections.blueprintPresentation} and its {@code configurations.blueprintTiers}; a tier's cost
 * tree is rebuilt from its flat {@code costs}, each addressed by its position.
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

  /** The graph a tier's cost walk covers, named when it refuses the catalogue. */
  private static final String COST_TREE = "The cost tree of a blueprint tier";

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

  /** The field of a cost or a tier holding its options. */
  private static final String OPTIONS = "options";

  private final List<Identity> blueprints = new ArrayList<>();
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
   * @param tierIndex the tier's index
   * @param tier the tier
   * @param resources the resource GUID of each cost, by its position
   */
  private record ReadTier(
      @Nullable Long tierIndex,
      @NotNull P4kBlueprintDto.Tier tier,
      @NotNull Map<JsonNode, String> resources) {}

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case BLUEPRINTS ->
          blueprints.add(
              new Identity(
                  P4kReducedCells.whole(row.get(RECORD_INDEX)),
                  P4kReducedCells.text(row.get(GUID)),
                  P4kReducedCells.text(row.get(CLASS_NAME)),
                  P4kReducedCells.text(row.get(RECORD_PATH)),
                  P4kReducedCells.identityOrigin(row)));
      case PRESENTATION -> {
        Long index = blueprintIndex(row);
        if (index != null) {
          presentations.put(index, row);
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
                  P4kReducedCells.sourcedLinks(row.get("dismantleBlacklistResources")));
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
      List<ReadTier> read =
          blueprint.recordIndex() == null
              ? List.of()
              : tiers.getOrDefault(blueprint.recordIndex(), List.of()).stream()
                  .sorted(
                      Comparator.comparing(
                          ReadTier::tierIndex, Comparator.nullsFirst(Comparator.naturalOrder())))
                  .toList();
      JsonNode presentation =
          P4kReducedCells.value(
              blueprint.recordIndex() == null ? null : presentations.get(blueprint.recordIndex()));
      List<P4kBlueprintDto.Tier> blueprintTiers = read.stream().map(ReadTier::tier).toList();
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
   * Reads the dismantle link of a blueprint.
   *
   * @param cell the cell of the link, or {@code null}
   * @return the link
   */
  @NotNull
  private static P4kSourced<P4kBlueprintDto.Dismantle> dismantle(@Nullable JsonNode cell) {
    JsonNode dismantle = P4kReducedCells.value(cell);
    return dismantle.isObject() && P4kReducedCells.unreadable(cell, "").isEmpty()
        ? new P4kSourced<>(
            new P4kBlueprintDto.Dismantle(
                P4kReducedCells.text(dismantle.get("processGuid")),
                P4kReducedCells.integer(dismantle.get("tier"))),
            P4kReducedCells.origin(cell))
        : P4kSourced.missing(P4kReducedCells.gap(cell));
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
  private static List<P4kBlueprintDto.Ingredient> ingredients(
      @NotNull JsonNode presentation, @NotNull List<ReadTier> read) {
    Map<Long, ReadTier> byIndex = new HashMap<>();
    read.forEach(tier -> byIndex.put(tier.tierIndex(), tier));
    List<P4kBlueprintDto.Ingredient> out = new ArrayList<>();
    for (JsonNode ingredient : P4kReducedCells.list(presentation.get("ingredients"))) {
      JsonNode cost = P4kReducedCells.value(ingredient.get("cost"));
      ReadTier tier = byIndex.get(P4kReducedCells.whole(cost.get("tierIndex")));
      out.add(new P4kBlueprintDto.Ingredient(tier == null ? null : tier.resources().get(cost)));
    }
    return out;
  }

  /**
   * Reads one tier row and rebuilds its cost tree from the costs it addresses by position.
   *
   * @param row the {@code configurations.blueprintTiers} row
   * @return the tier
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the cost tree expands to more nodes than {@link P4kReducedGraphWalk} allows
   */
  @NotNull
  private static ReadTier tier(@NotNull JsonNode row) {
    Map<JsonNode, JsonNode> costs = new HashMap<>();
    Map<JsonNode, String> resources = new HashMap<>();
    for (JsonNode cost : P4kReducedCells.list(row.get("costs"))) {
      JsonNode position = P4kReducedCells.value(cost.get("position"));
      costs.put(position, cost);
      resources.put(
          position,
          P4kReducedCells.link(P4kReducedCells.value(cost.get("meaning")).get("resourceGuid")));
    }
    P4kReducedGraphWalk<JsonNode> walk = new P4kReducedGraphWalk<>(COST_TREE);
    List<P4kBlueprintDto.CostLine> optional = new ArrayList<>();
    P4kReducedCells.list(row.get("optional"))
        .forEach(position -> optional.add(costLine(position, costs, walk)));
    JsonNode mandatoryPosition = P4kReducedCells.value(row.get("mandatory"));
    P4kBlueprintDto.CostLine mandatory = costLine(mandatoryPosition, costs, walk);
    boolean readable =
        Stream.of("costs", "mandatory", "optional")
                .allMatch(cell -> P4kReducedCells.unreadable(row.get(cell), "").isEmpty())
            && (!mandatoryPosition.isObject() || isWhole(mandatory))
            && optional.stream().allMatch(P4kReducedBlueprints::isWhole);
    return new ReadTier(
        P4kReducedCells.whole(row.get("tierIndex")),
        new P4kBlueprintDto.Tier(
            P4kReducedCells.sourcedInteger(row.get("craftTimeSeconds")),
            mandatory,
            optional,
            P4kReducedCells.strictest(row),
            readable),
        resources);
  }

  /**
   * Whether a cost line and those below it are all there and each resource and item line names what
   * it costs.
   *
   * @param line the cost line, or {@code null} for a position without one
   * @return {@code false} when the tier states a cost the catalogue does not give
   */
  private static boolean isWhole(@Nullable P4kBlueprintDto.CostLine line) {
    if (line == null) {
      return false;
    }
    boolean named =
        switch (line.kind()) {
          case "resource" -> line.resourceGuid() != null;
          case "item" -> line.itemGuid() != null;
          case null, default -> true;
        };
    return named
        && (line.options() == null
            || line.options().stream().allMatch(P4kReducedBlueprints::isWhole));
  }

  /**
   * Builds the cost line at a position with its options.
   *
   * @param position the position
   * @param costs the tier's costs by position
   * @param walk the walk over the tier's cost tree
   * @return the cost line, or {@code null} when the tier has no cost there or the walk does not
   *     enter it
   */
  @Nullable
  private static P4kBlueprintDto.CostLine costLine(
      @NotNull JsonNode position,
      @NotNull Map<JsonNode, JsonNode> costs,
      @NotNull P4kReducedGraphWalk<JsonNode> walk) {
    JsonNode cost = costs.get(position);
    if (cost == null || !walk.enter(position)) {
      return null;
    }
    JsonNode meaning = P4kReducedCells.value(cost.get("meaning"));
    List<P4kBlueprintDto.CostLine> options = new ArrayList<>();
    P4kReducedCells.list(meaning.get(OPTIONS))
        .forEach(option -> options.add(costLine(option, costs, walk)));
    walk.leave(position);
    JsonNode context = P4kReducedCells.value(cost.get("context"));
    List<P4kBlueprintDto.Modifier> modifiers = new ArrayList<>();
    P4kReducedCells.list(context.get("modifiers")).forEach(m -> modifiers.add(modifier(m)));
    JsonNode debugName = P4kReducedCells.value(meaning.get("debugName"));
    return new P4kBlueprintDto.CostLine(
        P4kReducedCells.text(meaning.get("type")),
        P4kReducedCells.integer(meaning.get("count")),
        debugName.isObject() ? P4kReducedCells.text(debugName.get("sourceText")) : null,
        options,
        P4kReducedCells.link(meaning.get("resourceGuid")),
        P4kReducedCells.link(meaning.get("itemGuid")),
        P4kReducedCells.number(meaning.get("quantityScu")),
        P4kReducedCells.integer(meaning.get("quantityUnits")),
        P4kReducedCells.integer(meaning.get("minQuality")),
        P4kReducedCells.number(context.get("quantityMultiplier")),
        modifiers,
        position(position));
  }

  /**
   * Reads a cost position, {@code {tierIndex, root: {type, index?}, options: [...]}}.
   *
   * @param position the position
   * @return the position
   */
  @NotNull
  private static P4kBlueprintDto.Position position(@NotNull JsonNode position) {
    JsonNode root = P4kReducedCells.field(position, "root");
    List<Integer> options = new ArrayList<>();
    for (JsonNode option : P4kReducedCells.list(position.get(OPTIONS))) {
      options.add(P4kReducedCells.integer(option));
    }
    return new P4kBlueprintDto.Position(
        P4kReducedCells.integer(position.get("tierIndex")),
        P4kReducedCells.text(root.get("type")),
        P4kReducedCells.integer(root.get("index")),
        options);
  }

  /**
   * Reads one quality modifier of a cost.
   *
   * @param modifier the modifier
   * @return the modifier with its ranges
   */
  @NotNull
  private static P4kBlueprintDto.Modifier modifier(@NotNull JsonNode modifier) {
    List<P4kBlueprintDto.Range> ranges = new ArrayList<>();
    for (JsonNode range : P4kReducedCells.list(modifier.get("ranges"))) {
      ranges.add(
          new P4kBlueprintDto.Range(
              P4kReducedCells.text(range.get("kind")),
              P4kReducedCells.number(range.get("startQuality")),
              P4kReducedCells.number(range.get("endQuality")),
              P4kReducedCells.number(range.get("atStart")),
              P4kReducedCells.number(range.get("atEnd"))));
    }
    return new P4kBlueprintDto.Modifier(P4kReducedCells.link(modifier.get("propertyGuid")), ranges);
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
    JsonNode data =
        P4kReducedCells.field(P4kReducedCells.value(row.get(BLUEPRINT)), "processSpecificData");
    return new P4kDismantleProcessDto(
        P4kReducedCells.text(row.get(GUID)),
        P4kReducedCells.sourcedNumber(data.get("efficiency")),
        P4kReducedCells.sourcedInteger(data.get("timeSeconds")));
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
