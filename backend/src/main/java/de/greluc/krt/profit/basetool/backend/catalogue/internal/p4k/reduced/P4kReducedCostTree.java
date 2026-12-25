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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * Rebuilds the cost tree of a {@code configurations.blueprintTiers} row from its flat {@code
 * costs}, each addressed by its position. A value the catalogue states but cannot read is named in
 * the part it belongs to, a list entry it does not give is {@code null}, so a correction can supply
 * either (REQ-P4K-003, REQ-P4K-092).
 */
final class P4kReducedCostTree {

  /** The field of a tier holding its costs. */
  static final String COSTS = "costs";

  /** The graph the walk covers, named when it refuses the catalogue. */
  private static final String COST_TREE = "The cost tree of a blueprint tier";

  private static final String MANDATORY = "mandatory";
  private static final String OPTIONAL = "optional";
  private static final String OPTIONS = "options";
  private static final String MODIFIERS = "modifiers";
  private static final String RANGES = "ranges";
  private static final String POSITION = "position";

  /** The fields of a cost's {@code meaning} by the component of the line they fill. */
  private static final Map<String, String> MEANING =
      Map.of(
          "kind", "type",
          "count", "count",
          "slot", "debugName",
          "resourceGuid", "resourceGuid",
          "itemGuid", "itemGuid",
          "quantityScu", "quantityScu",
          "quantityUnits", "quantityUnits",
          "minQuality", "minQuality");

  /** The fields of a cost's {@code context} by the component of the line they fill. */
  private static final Map<String, String> CONTEXT = sameName("quantityMultiplier");

  /** The fields of a modifier by its component. */
  private static final Map<String, String> MODIFIER = sameName("propertyGuid");

  /** The fields of a modifier's range by its component. */
  private static final Map<String, String> RANGE =
      sameName("kind", "startQuality", "endQuality", "atStart", "atEnd");

  /** The costs of the tier by position. */
  private final Map<JsonNode, JsonNode> costs = new HashMap<>();

  private final P4kReducedGraphWalk<JsonNode> walk = new P4kReducedGraphWalk<>(COST_TREE);

  /**
   * Indexes the costs of a tier; a cost without a readable position belongs nowhere.
   *
   * @param row the tier row
   */
  private P4kReducedCostTree(@NotNull JsonNode row) {
    for (JsonNode cost : P4kReducedCells.list(row.get(COSTS))) {
      JsonNode position = P4kReducedCells.value(cost.get(POSITION));
      if (position.isObject()) {
        costs.put(position, cost);
      }
    }
  }

  /**
   * Reads a tier.
   *
   * @param row the {@code configurations.blueprintTiers} row
   * @return the tier with its costs
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when the cost tree expands to more nodes than {@link P4kReducedGraphWalk} allows
   */
  @NotNull
  static P4kBlueprintDto.Tier tier(@NotNull JsonNode row) {
    P4kReducedCostTree tree = new P4kReducedCostTree(row);
    List<P4kBlueprintDto.CostLine> optional = tree.lines(row.get(OPTIONAL));
    JsonNode position = P4kReducedCells.value(row.get(MANDATORY));
    P4kBlueprintDto.CostLine mandatory = tree.line(position);
    Set<String> unread = unread(row, Map.of(), OPTIONAL);
    if (mandatory == null
        && (position.isObject()
            || P4kReducedCells.isUnreadable(row.get(MANDATORY))
            || P4kReducedCells.isUnreadable(row.get(COSTS)))) {
      unread.add(MANDATORY);
    }
    return new P4kBlueprintDto.Tier(
        P4kReducedCells.sourcedInteger(row.get("craftTimeSeconds")),
        mandatory,
        optional,
        P4kReducedCells.strictest(row),
        unread);
  }

  /**
   * Builds the cost lines at the positions of a list.
   *
   * @param positions the cell of the list, or {@code null}
   * @return the lines in stored order, {@code null} for a position without a cost
   */
  @NotNull
  private List<P4kBlueprintDto.CostLine> lines(@Nullable JsonNode positions) {
    List<P4kBlueprintDto.CostLine> lines = new ArrayList<>();
    P4kReducedCells.list(positions).forEach(position -> lines.add(line(position)));
    return lines;
  }

  /**
   * Builds the cost line at a position with its options.
   *
   * @param position the position
   * @return the cost line, or {@code null} when the tier has no cost there or the walk does not
   *     enter it
   */
  @Nullable
  private P4kBlueprintDto.CostLine line(@NotNull JsonNode position) {
    JsonNode cost = costs.get(position);
    if (cost == null || !walk.enter(position)) {
      return null;
    }
    JsonNode meaning = P4kReducedCells.value(cost.get("meaning"));
    final List<P4kBlueprintDto.CostLine> options = lines(meaning.get(OPTIONS));
    walk.leave(position);
    JsonNode context = P4kReducedCells.value(cost.get("context"));
    JsonNode debugName = P4kReducedCells.value(meaning.get("debugName"));
    Set<String> unread = unread(cost.get("meaning"), MEANING, OPTIONS);
    unread.addAll(unread(cost.get("context"), CONTEXT, MODIFIERS));
    if (!P4kReducedCells.unreadable(position, "").isEmpty()) {
      unread.add(POSITION);
    }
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
        parts(context.get(MODIFIERS), P4kReducedCostTree::modifier),
        position(position),
        unread);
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
    return new P4kBlueprintDto.Modifier(
        P4kReducedCells.link(modifier.get("propertyGuid")),
        parts(modifier.get(RANGES), P4kReducedCostTree::range),
        unread(modifier, MODIFIER, RANGES));
  }

  @NotNull
  private static P4kBlueprintDto.Range range(@NotNull JsonNode range) {
    return new P4kBlueprintDto.Range(
        P4kReducedCells.text(range.get("kind")),
        P4kReducedCells.number(range.get("startQuality")),
        P4kReducedCells.number(range.get("endQuality")),
        P4kReducedCells.number(range.get("atStart")),
        P4kReducedCells.number(range.get("atEnd")),
        unread(range, RANGE, null));
  }

  /**
   * Reads the entries of a list.
   *
   * @param list the cell of the list, or {@code null}
   * @param reader reads an entry
   * @param <T> the entry type
   * @return the entries in stored order, {@code null} for one the catalogue cannot read
   */
  @NotNull
  private static <T> List<T> parts(@Nullable JsonNode list, @NotNull Function<JsonNode, T> reader) {
    List<T> parts = new ArrayList<>();
    for (JsonNode element : P4kReducedCells.elements(list)) {
      parts.add(
          P4kReducedCells.isUnreadable(element)
              ? null
              : reader.apply(P4kReducedCells.value(element)));
    }
    return parts;
  }

  /**
   * Names the components of a part whose cells cannot be read. An unreadable entry of the part's
   * list is no finding here, since the entry says so itself.
   *
   * @param node the cell the part is read from, or {@code null}
   * @param fields the fields by the component they fill
   * @param list the field and component of the part's list, or {@code null}
   * @return the components, all of them when the part itself cannot be read
   */
  @NotNull
  private static Set<String> unread(
      @Nullable JsonNode node, @NotNull Map<String, String> fields, @Nullable String list) {
    boolean none = P4kReducedCells.isUnreadable(node);
    Set<String> paths = P4kReducedCells.unreadable(node, "");
    Set<String> unread = new HashSet<>();
    fields.forEach((component, field) -> {
      if (none || paths.stream().anyMatch(path -> P4kReducedCells.isWithin(path, "." + field))) {
        unread.add(component);
      }
    });
    if (list != null && (none || P4kReducedCells.isUnreadable(P4kReducedCells.child(node, list)))) {
      unread.add(list);
    }
    return unread;
  }

  @NotNull
  @Unmodifiable
  private static Map<String, String> sameName(@NotNull String... components) {
    return Stream.of(components)
        .collect(Collectors.toUnmodifiableMap(Function.identity(), Function.identity()));
  }
}
