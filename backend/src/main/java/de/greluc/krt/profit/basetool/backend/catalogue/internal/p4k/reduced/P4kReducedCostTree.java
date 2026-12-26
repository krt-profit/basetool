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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Rebuilds the cost tree of a {@code configurations.blueprintTiers} row from its flat {@code
 * costs}, each addressed by its position. A value the catalogue states but the import cannot use is
 * named in the part it belongs to, a list entry it does not give is {@code null}, so a correction
 * can supply either (REQ-P4K-003, REQ-P4K-092).
 */
final class P4kReducedCostTree {

  /** The field of a tier holding its costs. */
  static final String COSTS = "costs";

  /** The graph the walk covers, named when it refuses the catalogue. */
  private static final String COST_TREE = "The cost tree of a blueprint tier";

  private static final String MANDATORY = P4kBlueprintDto.Position.MANDATORY;
  private static final String OPTIONAL = P4kBlueprintDto.Position.OPTIONAL;
  private static final String OPTIONS = "options";
  private static final String MODIFIERS = "modifiers";
  private static final String RANGES = "ranges";
  private static final String POSITION = "position";
  private static final String ROOT = "root";
  private static final String TIER_INDEX = "tierIndex";
  private static final String DEBUG_NAME = "debugName";
  private static final String SOURCE_TEXT = "sourceText";

  /**
   * A field of the catalogue that fills a component of a part.
   *
   * @param component the component's name
   * @param name the field's name
   * @param reader reads the field's cell, {@code null} for a value of another form
   */
  private record Field(
      @NotNull String component, @NotNull String name, @NotNull Function<JsonNode, ?> reader) {

    @NotNull
    static Field text(@NotNull String component, @NotNull String name) {
      return new Field(component, name, P4kReducedCells::text);
    }

    @NotNull
    static Field number(@NotNull String name) {
      return new Field(name, name, P4kReducedCells::number);
    }

    @NotNull
    static Field integer(@NotNull String name) {
      return new Field(name, name, P4kReducedCells::integer);
    }

    /**
     * A link; one that says it leads to no record is a value of its form.
     *
     * @param name the field's and the component's name
     * @return the field
     */
    @NotNull
    static Field link(@NotNull String name) {
      return new Field(name, name, cell -> P4kReducedCells.isNoLink(cell) ? null : cell);
    }

    /**
     * Whether the field of a part holds a value the import cannot use.
     *
     * @param part the part's cell
     * @param paths the unreadable cells of the part
     * @param required whether the part has to state the field
     * @return {@code true} when it or a cell inside cannot be read or has another form, and for a
     *     required field the part lacks
     */
    boolean isUnread(@Nullable JsonNode part, @NotNull Set<String> paths, boolean required) {
      return (required && P4kReducedCells.child(part, name).isMissingNode())
          || paths.stream().anyMatch(path -> P4kReducedCells.isWithin(path, "." + name))
          || P4kReducedCells.isUnusable(P4kReducedCells.child(part, name), reader);
    }
  }

  /** The fields of a cost's {@code meaning}. */
  private static final List<Field> MEANING =
      List.of(
          Field.text("kind", "type"),
          Field.integer("count"),
          new Field("slot", DEBUG_NAME, P4kReducedCostTree::usableSlot),
          Field.link("resourceGuid"),
          Field.link("itemGuid"),
          Field.number("quantityScu"),
          Field.integer("quantityUnits"),
          Field.integer("minQuality"));

  /** The fields of a cost's {@code context}. */
  private static final List<Field> CONTEXT = List.of(Field.number("quantityMultiplier"));

  /** The fields of a modifier. */
  private static final List<Field> MODIFIER = List.of(Field.link("propertyGuid"));

  /** The fields of a modifier's range. */
  private static final List<Field> RANGE =
      List.of(
          Field.text("kind", "kind"),
          Field.number("startQuality"),
          Field.number("endQuality"),
          Field.number("atStart"),
          Field.number("atEnd"));

  /** The components a cost's {@code meaning} has to state, by the kind of the line. */
  private static final Map<String, Set<String>> OF_KIND =
      Map.of(
          P4kBlueprintDto.CostLine.SELECT,
          Set.of("count", "slot", OPTIONS),
          P4kBlueprintDto.CostLine.RESOURCE,
          Set.of("resourceGuid", "quantityScu", "minQuality"),
          P4kBlueprintDto.CostLine.ITEM,
          Set.of("itemGuid", "quantityUnits", "minQuality"));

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
   * Reads a tier. One that gives no recipe counts as encrypted, since a correction has to supply
   * what it lacks and no export confirms that value (REQ-P4K-085).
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
    Set<String> unread = unread(row, List.of(), OPTIONAL, _ -> true);
    if (mandatory == null
        && (position.isObject()
            || P4kReducedCells.isNoObject(row.get(MANDATORY))
            || isNoList(row, COSTS))) {
      unread.add(MANDATORY);
    }
    P4kBlueprintDto.Tier tier =
        new P4kBlueprintDto.Tier(
            P4kReducedCells.sourcedInteger(row.get("craftTimeSeconds")),
            mandatory,
            optional,
            P4kReducedCells.strictest(row),
            unread);
    return tier.givesRecipe()
        ? tier
        : new P4kBlueprintDto.Tier(
            tier.craftTimeSeconds(), mandatory, optional, P4kValueOrigin.ENCRYPTED, unread);
  }

  /**
   * Marks a tier whose place among the tiers of its blueprint is unknown, so nothing takes its
   * craft time or its costs for those of a certain tier.
   *
   * @param tier the tier
   * @return the tier, unread
   */
  @NotNull
  static P4kBlueprintDto.Tier withoutPlace(@NotNull P4kBlueprintDto.Tier tier) {
    Set<String> unread = new HashSet<>(tier.unread());
    unread.add(TIER_INDEX);
    return new P4kBlueprintDto.Tier(
        P4kSourced.missing(P4kGap.UNREADABLE),
        tier.mandatory(),
        tier.optional(),
        P4kValueOrigin.ENCRYPTED,
        unread);
  }

  /**
   * Reads the resource a cost takes.
   *
   * @param meaning the cell of the cost's {@code meaning}, or {@code null}
   * @return the resource GUID, absent for a selection and an item line
   */
  @NotNull
  static P4kSourced<String> resource(@Nullable JsonNode meaning) {
    if (!P4kReducedCells.value(meaning).isObject()) {
      return P4kSourced.missing(P4kReducedCells.gap(meaning));
    }
    JsonNode kind = P4kReducedCells.child(meaning, "type");
    return switch (P4kReducedCells.text(kind)) {
      case null -> P4kSourced.missing(P4kReducedCells.gap(kind));
      case P4kBlueprintDto.CostLine.SELECT, P4kBlueprintDto.CostLine.ITEM -> P4kSourced.absent();
      default -> P4kReducedCells.sourcedLink(P4kReducedCells.child(meaning, "resourceGuid"));
    };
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
    String kind = P4kReducedCells.text(meaning.get("type"));
    Set<String> stated = kind == null ? Set.of() : OF_KIND.getOrDefault(kind, Set.of());
    Set<String> unread = unread(cost.get("meaning"), MEANING, OPTIONS, stated::contains);
    unread.addAll(unread(cost.get("context"), CONTEXT, MODIFIERS, _ -> true));
    if (isUnreadPlace(position)) {
      unread.add(POSITION);
    }
    return new P4kBlueprintDto.CostLine(
        kind,
        P4kReducedCells.integer(meaning.get("count")),
        P4kReducedCells.text(P4kReducedCells.child(meaning.get(DEBUG_NAME), SOURCE_TEXT)),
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
    JsonNode root = P4kReducedCells.field(position, ROOT);
    List<Integer> options = new ArrayList<>();
    for (JsonNode option : P4kReducedCells.list(position.get(OPTIONS))) {
      options.add(P4kReducedCells.integer(option));
    }
    return new P4kBlueprintDto.Position(
        P4kReducedCells.integer(position.get(TIER_INDEX)),
        P4kReducedCells.text(root.get("type")),
        P4kReducedCells.integer(root.get("index")),
        options);
  }

  /**
   * Whether a cost position lacks a value or holds one the import cannot use.
   *
   * @param position the position
   * @return {@code true} without a readable tier index, root, root index of an optional cost or
   *     list of option indices
   */
  static boolean isUnreadPlace(@NotNull JsonNode position) {
    P4kBlueprintDto.Position place = position(position);
    return place.tierIndex() == null
        || place.root() == null
        || (OPTIONAL.equals(place.root()) && place.rootIndex() == null)
        || !P4kReducedCells.value(position.get(OPTIONS)).isArray()
        || Objects.requireNonNull(place.options()).contains(null);
  }

  /**
   * Reads the cell of a selection's name as the import can use it.
   *
   * @param debugName the cell
   * @return the cell, or {@code null} when it holds no game text or a text of another form
   */
  @Nullable
  private static JsonNode usableSlot(@NotNull JsonNode debugName) {
    return P4kReducedCells.isNoObject(debugName)
            || P4kReducedCells.isUnusable(
                P4kReducedCells.child(debugName, SOURCE_TEXT), P4kReducedCells::text)
        ? null
        : debugName;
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
        unread(modifier, MODIFIER, RANGES, _ -> true));
  }

  @NotNull
  private static P4kBlueprintDto.Range range(@NotNull JsonNode range) {
    return new P4kBlueprintDto.Range(
        P4kReducedCells.text(range.get("kind")),
        P4kReducedCells.number(range.get("startQuality")),
        P4kReducedCells.number(range.get("endQuality")),
        P4kReducedCells.number(range.get("atStart")),
        P4kReducedCells.number(range.get("atEnd")),
        unread(range, RANGE, null, _ -> true));
  }

  /**
   * Reads the entries of a list.
   *
   * @param list the cell of the list, or {@code null}
   * @param reader reads an entry
   * @param <T> the entry type
   * @return the entries in stored order, {@code null} for one that is no readable object
   */
  @NotNull
  private static <T> List<T> parts(@Nullable JsonNode list, @NotNull Function<JsonNode, T> reader) {
    List<T> parts = new ArrayList<>();
    for (JsonNode element : P4kReducedCells.elements(list)) {
      parts.add(
          P4kReducedCells.value(element).isObject()
              ? reader.apply(P4kReducedCells.value(element))
              : null);
    }
    return parts;
  }

  private static boolean isNoList(@Nullable JsonNode part, @NotNull String name) {
    JsonNode list = P4kReducedCells.child(part, name);
    return list.isMissingNode() || P4kReducedCells.isNoList(list);
  }

  /**
   * Names the components of a part whose cells hold no value the import can use. An unreadable
   * entry of the part's list is no finding here, since the entry says so itself.
   *
   * @param node the cell the part is read from, or {@code null}
   * @param fields the fields of the part
   * @param list the field and component of the part's list, or {@code null}
   * @param required tells which components the part has to state
   * @return the components, all of them when the part itself cannot be read
   */
  @NotNull
  private static Set<String> unread(
      @Nullable JsonNode node,
      @NotNull List<Field> fields,
      @Nullable String list,
      @NotNull Predicate<String> required) {
    boolean none = P4kReducedCells.isNoObject(node);
    Set<String> paths = P4kReducedCells.unreadable(node, "");
    Set<String> unread =
        fields.stream()
            .filter(field -> none || field.isUnread(node, paths, required.test(field.component())))
            .map(Field::component)
            .collect(Collectors.toCollection(HashSet::new));
    if (list != null
        && (none
            || (required.test(list)
                ? isNoList(node, list)
                : P4kReducedCells.isNoList(P4kReducedCells.child(node, list))))) {
      unread.add(list);
    }
    return unread;
  }
}
