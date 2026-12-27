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

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponHeat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads one row of {@code configurations.weaponActions}: the fire modes, their kinds and tool
 * values, the tractor beam and the damage per second and damage ranges of each beam of a weapon.
 * Its {@code actionNodes} form a graph by index: a {@code sequence} or {@code parallel} node stands
 * for its children, a {@code charged} or {@code wrapped} node fires its one child. Each walk over
 * the graph is bounded by a {@link P4kReducedGraphWalk}.
 */
final class P4kReducedWeaponActions {

  /** The graph the walks cover, named when one refuses the catalogue. */
  private static final String GRAPH = "The action graph of a weapon";

  /** The node kind whose children are fire modes of their own. */
  private static final Set<String> COMPOSITE = Set.of("sequence", "parallel");

  /** The node kinds that fire their one child and take its fire rate. */
  private static final Set<String> WRAPPING = Set.of("charged", "wrapped");

  /** The node kinds that pick one of several children. */
  private static final Set<String> CONDITIONAL = Set.of("conditional", "dynamicConditional");

  /** The node kind of a tractor beam. */
  private static final String TRACTOR_BEAM = "tractorBeam";

  /** The node kind of a salvage or repair beam. */
  private static final String SALVAGE_REPAIR = "salvageRepair";

  /** The node kind of a healing beam. */
  private static final String HEALING_BEAM = "healingBeam";

  /** The node kind of a gathering beam. */
  private static final String GATHERING_BEAM = "gatheringBeam";

  /** The node kind of a damage or mining beam. */
  private static final String BEAM = "beam";

  /** The field of a node's payload stating its damage per second. */
  private static final String DAMAGE_PER_SECOND = "damagePerSecond";

  /** The one unit a beam's {@code damagePerSecond} is read in. */
  private static final String DAMAGE_POINTS_PER_SECOND = "damagePointsPerSecond";

  /** The one unit a beam's damage ranges are read in. */
  private static final String METRES = "metres";

  /** The suffix of the field that states the unit of a beam value. */
  private static final String UNIT = "Unit";

  /** The beam damage payload that states one amount per damage type. */
  private static final String CHANNELS_PAYLOAD = "channels";

  /** The beam damage payload that states the total of a damage parameter set. */
  private static final String PARAMETERS_PAYLOAD = "parameters";

  /** The field of a node's kind and of a tagged union holding its type. */
  private static final String TYPE = "type";

  /** The field of a tagged union holding its payload. */
  private static final String VALUE = "value";

  /** The field of a child entry and of a wrapping node naming the child. */
  private static final String WEAPON_ACTION = "weaponAction";

  /** What the paths of a row begin with. */
  private static final String DATASET = "weaponActions.";

  /** The path of a node's payload in a row. */
  private static final String PAYLOAD = DATASET + "actionNodes.kind.value";

  /** The field of a row naming the node of its aim action. */
  private static final String AIM_ACTION = "aimAction";

  /** The field of a row naming the nodes of its fire actions. */
  private static final String FIRE_ACTIONS = "fireActions";

  /** The paths of a payload's links to the node's children. */
  private static final Set<String> CHILD_LINKS =
      Set.of(
          PAYLOAD + ".weaponAction",
          PAYLOAD + ".weaponActions",
          PAYLOAD + ".sequenceEntries",
          PAYLOAD + ".conditionalWeaponActions",
          PAYLOAD + ".defaultWeaponAction");

  /** The tool values of a tool beam that states none. */
  private static final P4kItemStats.Tool NO_TOOL_VALUE =
      new P4kItemStats.Tool(null, null, null, null, null);

  /** The heat of a node that states none. */
  static final WeaponHeat NO_HEAT = new WeaponHeat(null, null, null, null);

  /** The six damage channels. */
  private static final List<String> CHANNELS =
      List.of("physical", "energy", "distortion", "thermal", "biochemical", "stun");

  /** The row's action nodes. */
  private final List<JsonNode> nodes;

  /**
   * Wraps one row.
   *
   * @param row the {@code configurations.weaponActions} row
   */
  private P4kReducedWeaponActions(@NotNull JsonNode row) {
    this.nodes = P4kReducedCells.list(row.get("actionNodes"));
  }

  /**
   * The weapon part of one row.
   *
   * @param fireActions the fire modes in stored order
   * @param tractorBeam the first tractor beam the aim and fire actions reach, or {@code null}
   * @param modeKinds the kind of each slot of {@code fireActions}, by slot
   * @param modeTools the tool values of each slot whose node is a tool beam stating one, by slot
   */
  record Read(
      @NotNull List<P4kItemStats.FireAction> fireActions,
      @Nullable P4kItemStats.TractorBeam tractorBeam,
      @NotNull List<WeaponFireModeKind> modeKinds,
      @NotNull Map<Integer, P4kItemStats.Tool> modeTools) {}

  /**
   * Reads the fire modes and the tractor beam of a row.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return what the row states; no fire action and no tractor beam when it does not tell which
   *     comes first
   * @throws
   *     de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException
   *     when a walk over the graph enters more nodes than {@link P4kReducedGraphWalk} allows
   */
  @NotNull
  static Read read(@NotNull JsonNode row) {
    P4kReducedWeaponActions actions = new P4kReducedWeaponActions(row);
    List<Integer> fireRoots = new ArrayList<>();
    P4kReducedCells.list(row.get(FIRE_ACTIONS))
        .forEach(root -> fireRoots.add(P4kReducedCells.integer(root)));
    List<P4kItemStats.FireAction> fireActions = new ArrayList<>();
    P4kReducedGraphWalk<Integer> fireModes = new P4kReducedGraphWalk<>(GRAPH);
    fireRoots.forEach(root -> actions.expand(root, fireModes, fireActions));
    List<Integer> order = new ArrayList<>();
    P4kReducedGraphWalk<Integer> reach = new P4kReducedGraphWalk<>(GRAPH);
    actions.walk(P4kReducedCells.integer(row.get(AIM_ACTION)), reach, order);
    fireRoots.forEach(root -> actions.walk(root, reach, order));
    List<WeaponFireModeKind> modeKinds = new ArrayList<>(fireRoots.size());
    Map<Integer, P4kItemStats.Tool> modeTools = new HashMap<>();
    for (int slot = 0; slot < fireRoots.size(); slot++) {
      Integer root = fireRoots.get(slot);
      modeKinds.add(actions.modeKind(root));
      P4kItemStats.Tool tool = actions.modeTool(root);
      if (tool != null) {
        modeTools.put(slot, tool);
      }
    }
    boolean placed = isPlaced(row);
    return new Read(
        placed ? List.copyOf(fireActions) : List.of(),
        placed ? actions.firstTractorBeam(order) : null,
        List.copyOf(modeKinds),
        Map.copyOf(modeTools));
  }

  /**
   * Whether a row tells how its actions hang together, so that its fire modes have certain places.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return {@code false} when a cell other than a value of one action cannot be read
   */
  static boolean isPlaced(@NotNull JsonNode row) {
    return P4kReducedStatForms.unusable(P4kReducedItemStats.Paths.WEAPON_ACTIONS, row).stream()
        .allMatch(path ->
            !path.equals(PAYLOAD)
                && P4kReducedCells.isWithin(path, PAYLOAD)
                && CHILD_LINKS.stream().noneMatch(link -> P4kReducedCells.isWithin(path, link)));
  }

  /**
   * Lists the links of a row to an action node it does not have.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return the paths, that of a node's payload for a link to a child
   */
  @NotNull
  static Set<String> linksToNoNode(@NotNull JsonNode row) {
    P4kReducedWeaponActions actions = new P4kReducedWeaponActions(row);
    Set<String> paths = new HashSet<>();
    if (actions.isBeyondNodes(P4kReducedCells.integer(row.get(AIM_ACTION)))) {
      paths.add(DATASET + AIM_ACTION);
    }
    if (P4kReducedCells.list(row.get(FIRE_ACTIONS)).stream()
        .map(P4kReducedCells::integer)
        .anyMatch(actions::isBeyondNodes)) {
      paths.add(DATASET + FIRE_ACTIONS);
    }
    if (IntStream.range(0, actions.nodes.size())
        .mapToObj(actions::kind)
        .filter(Objects::nonNull)
        .flatMap(kind -> children(kind).stream())
        .anyMatch(actions::isBeyondNodes)) {
      paths.add(PAYLOAD);
    }
    return paths;
  }

  /**
   * Reads a damage object written plain or as a tagged union around the channels.
   *
   * @param node the node, or {@code null}
   * @return the damage, or {@code null} when the node holds no object
   */
  @Nullable
  static DamageByType damage(@Nullable JsonNode node) {
    JsonNode value = P4kReducedCells.value(node);
    if (value.isObject() && value.has(TYPE) && P4kReducedCells.value(value.get(VALUE)).isObject()) {
      value = P4kReducedCells.value(value.get(VALUE));
    }
    if (!value.isObject()) {
      return null;
    }
    List<Double> amounts = new ArrayList<>(CHANNELS.size());
    for (String channel : CHANNELS) {
      amounts.add(P4kReducedCells.number(value.get(channel)));
    }
    return new DamageByType(
        amounts.get(0),
        amounts.get(1),
        amounts.get(2),
        amounts.get(3),
        amounts.get(4),
        amounts.get(5));
  }

  /**
   * Reads the values of every beam node of one row.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return the values by the node's {@code sourceValueOrdinal}, the first node of an ordinal
   *     counting; a beam that states none of its values is left out
   */
  @NotNull
  static Map<String, P4kItemStats.Beam> beams(@NotNull JsonNode row) {
    Map<String, P4kItemStats.Beam> out = new HashMap<>();
    for (JsonNode node : P4kReducedCells.list(row.get("actionNodes"))) {
      JsonNode kind = P4kReducedCells.field(node, "kind");
      String ordinal = P4kReducedCells.text(node.get("sourceValueOrdinal"));
      if (ordinal != null && BEAM.equals(P4kReducedCells.text(kind.get(TYPE)))) {
        P4kItemStats.Beam beam = beam(P4kReducedCells.value(kind.get(VALUE)));
        if (beam != null) {
          out.putIfAbsent(ordinal, beam);
        }
      }
    }
    return Map.copyOf(out);
  }

  /**
   * Reads the heat and spin-up of every firing node of one row.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return the values by the node's {@code sourceValueOrdinal}, the first node of an ordinal
   *     counting; a node that states none is left out
   */
  @NotNull
  static Map<String, WeaponHeat> heats(@NotNull JsonNode row) {
    Map<String, WeaponHeat> out = new HashMap<>();
    for (JsonNode node : P4kReducedCells.list(row.get("actionNodes"))) {
      String ordinal = P4kReducedCells.text(node.get("sourceValueOrdinal"));
      JsonNode action = P4kReducedCells.value(P4kReducedCells.field(node, "kind").get(VALUE));
      WeaponHeat heat =
          new WeaponHeat(
              P4kReducedCells.number(action.get("heatPerShot")),
              P4kReducedCells.number(action.get("spinUpTime")),
              P4kReducedCells.number(action.get("spinDownTime")),
              P4kReducedCells.bool(action.get("fireDuringSpinUp")));
      if (ordinal != null && !NO_HEAT.equals(heat)) {
        out.putIfAbsent(ordinal, heat);
      }
    }
    return Map.copyOf(out);
  }

  /**
   * Reads the values of one beam: its damage per second and its two damage ranges. A pair of ranges
   * whose zero-damage range lies below its full-damage range states neither.
   *
   * @param beam the beam node's {@code kind.value}
   * @return the values, or {@code null} when the beam states none of them
   */
  @Nullable
  private static P4kItemStats.Beam beam(@NotNull JsonNode beam) {
    Double perSecond = perSecond(beam);
    Double full = range(beam, "fullDamageRange");
    Double zero = range(beam, "zeroDamageRange");
    if (full != null && zero != null && zero < full) {
      full = null;
      zero = null;
    }
    return perSecond == null && full == null && zero == null
        ? null
        : new P4kItemStats.Beam(perSecond, full, zero);
  }

  /**
   * Reads one damage range of a beam, whose unit the field named after it plus {@code Unit} states.
   *
   * @param beam the beam node's {@code kind.value}
   * @param field the range's field
   * @return the range in metres, or {@code null} when it is absent, in another unit or not positive
   */
  @Nullable
  private static Double range(@NotNull JsonNode beam, @NotNull String field) {
    if (!METRES.equals(P4kReducedCells.text(beam.get(field + UNIT)))) {
      return null;
    }
    Double range = P4kReducedCells.number(beam.get(field));
    return range == null || range <= 0 ? null : range;
  }

  /**
   * Reads the damage per second of one beam: the sum of its six damage types for a {@code channels}
   * payload, its {@code damageTotal} for a {@code parameters} payload.
   *
   * @param beam the beam node's {@code kind.value}
   * @return the damage in damage points per second, or {@code null} when the beam states another
   *     unit or payload, leaves a damage type unstated, states a negative one or a total that is
   *     not positive
   */
  @Nullable
  private static Double perSecond(@NotNull JsonNode beam) {
    if (!DAMAGE_POINTS_PER_SECOND.equals(
        P4kReducedCells.text(beam.get(DAMAGE_PER_SECOND + UNIT)))) {
      return null;
    }
    JsonNode damage = P4kReducedCells.field(beam, DAMAGE_PER_SECOND);
    String payload = P4kReducedCells.text(damage.get(TYPE));
    JsonNode inputs = P4kReducedCells.value(damage.get(VALUE));
    Double total = null;
    if (CHANNELS_PAYLOAD.equals(payload)) {
      total = channelSum(inputs);
    } else if (PARAMETERS_PAYLOAD.equals(payload)) {
      total = P4kReducedCells.number(inputs.get("damageTotal"));
    }
    return total == null || total <= 0 ? null : total;
  }

  /**
   * Sums the six damage types of a {@code channels} payload.
   *
   * @param channels the payload's value
   * @return the sum, or {@code null} when a type is unstated or negative
   */
  @Nullable
  private static Double channelSum(@NotNull JsonNode channels) {
    double sum = 0;
    for (String channel : CHANNELS) {
      Double amount = P4kReducedCells.number(channels.get(channel));
      if (amount == null || amount < 0) {
        return null;
      }
      sum += amount;
    }
    return sum;
  }

  /**
   * Adds the fire modes a node stands for: its children for a composite node, else the node.
   *
   * @param index the node index, or {@code null}
   * @param graph the walk the node belongs to
   * @param out the fire modes so far
   */
  private void expand(
      @Nullable Integer index,
      @NotNull P4kReducedGraphWalk<Integer> graph,
      @NotNull List<P4kItemStats.FireAction> out) {
    JsonNode kind = kind(index);
    if (index == null || kind == null || !graph.enter(index)) {
      return;
    }
    if (COMPOSITE.contains(type(kind))) {
      children(kind).forEach(child -> expand(child, graph, out));
    } else {
      out.add(fireAction(kind));
    }
    graph.leave(index);
  }

  /**
   * Reads one fire mode; a wrapping node without a fire rate of its own takes its child's.
   *
   * @param kind the node's kind
   * @return the fire mode
   */
  @NotNull
  private P4kItemStats.FireAction fireAction(@NotNull JsonNode kind) {
    JsonNode payload = P4kReducedCells.value(kind.get(VALUE));
    Double fireRate = P4kReducedCells.number(payload.get("fireRate"));
    if (fireRate == null && WRAPPING.contains(type(kind))) {
      JsonNode inner = kind(P4kReducedCells.integer(payload.get(WEAPON_ACTION)));
      if (inner != null) {
        fireRate = P4kReducedCells.number(P4kReducedCells.value(inner.get(VALUE)).get("fireRate"));
      }
    }
    return new P4kItemStats.FireAction(
        fireRate,
        P4kReducedCells.text(payload.get("hitType")),
        damage(payload.get(DAMAGE_PER_SECOND)));
  }

  /**
   * Lists the nodes reachable from one node depth first, the node before its children.
   *
   * @param index the node index, or {@code null}
   * @param graph the walk the node belongs to
   * @param out the visited node indices in order
   */
  private void walk(
      @Nullable Integer index,
      @NotNull P4kReducedGraphWalk<Integer> graph,
      @NotNull List<Integer> out) {
    JsonNode kind = kind(index);
    if (index == null || kind == null || !graph.enter(index)) {
      return;
    }
    out.add(index);
    children(kind).forEach(child -> walk(child, graph, out));
    graph.leave(index);
  }

  /**
   * Returns the first tractor beam among visited nodes.
   *
   * @param order the visited node indices
   * @return the tractor beam, or {@code null} when none was visited
   */
  @Nullable
  private P4kItemStats.TractorBeam firstTractorBeam(@NotNull List<Integer> order) {
    for (Integer index : order) {
      JsonNode kind = kind(index);
      if (kind != null && TRACTOR_BEAM.equals(type(kind))) {
        JsonNode payload = P4kReducedCells.value(kind.get(VALUE));
        return new P4kItemStats.TractorBeam(
            P4kReducedCells.number(payload.get("maxForce")),
            P4kReducedCells.number(payload.get("maxDistance")),
            P4kReducedCells.number(payload.get("fullStrengthDistance")),
            P4kReducedCells.number(payload.get("maxVolume")));
      }
    }
    return null;
  }

  /**
   * Returns the kind of the fire mode a slot of {@code fireActions} points at.
   *
   * @param index the node index, or {@code null}
   * @return the node's kind, {@link WeaponFireModeKind#OTHER} for no readable node
   */
  @NotNull
  private WeaponFireModeKind modeKind(@Nullable Integer index) {
    JsonNode kind = kind(index);
    return WeaponFireModeKind.ofAction(kind == null ? null : type(kind));
  }

  /**
   * Returns the tool values of the node a slot of {@code fireActions} points at.
   *
   * @param index the node index, or {@code null}
   * @return the values of a salvage or repair, healing or gathering beam, or {@code null} for
   *     another node or one that states none of its values
   */
  @Nullable
  private P4kItemStats.Tool modeTool(@Nullable Integer index) {
    JsonNode kind = kind(index);
    if (kind == null) {
      return null;
    }
    JsonNode payload = P4kReducedCells.value(kind.get(VALUE));
    String type = type(kind);
    P4kItemStats.Tool tool;
    if (SALVAGE_REPAIR.equals(type)) {
      tool =
          new P4kItemStats.Tool(
              positive(payload, "maxHealthRepairRate"),
              positive(payload, "maxDamageMapRepairRate"),
              positive(payload, "materialEfficiency"),
              null,
              null);
    } else if (HEALING_BEAM.equals(type)) {
      tool = new P4kItemStats.Tool(null, null, null, positive(payload, "mSCUPerSec"), null);
    } else if (GATHERING_BEAM.equals(type)) {
      tool = new P4kItemStats.Tool(null, null, null, null, positive(payload, "collectionRate"));
    } else {
      return null;
    }
    return NO_TOOL_VALUE.equals(tool) ? null : tool;
  }

  /**
   * Reads a positive number of a node's payload.
   *
   * @param payload the node's {@code kind.value}
   * @param field the number's field
   * @return the number, or {@code null} when it is absent or not positive
   */
  @Nullable
  private static Double positive(@NotNull JsonNode payload, @NotNull String field) {
    Double value = P4kReducedCells.number(payload.get(field));
    return value == null || value <= 0 ? null : value;
  }

  /**
   * Returns the child indices of a node's kind.
   *
   * @param kind the node's kind
   * @return the children in stored order; an unreadable child is {@code null}
   */
  @NotNull
  private static List<Integer> children(@NotNull JsonNode kind) {
    String type = type(kind);
    JsonNode payload = P4kReducedCells.value(kind.get(VALUE));
    List<Integer> out = new ArrayList<>();
    if ("parallel".equals(type)) {
      P4kReducedCells.list(payload.get("weaponActions"))
          .forEach(child -> out.add(P4kReducedCells.integer(child)));
    } else if ("sequence".equals(type)) {
      P4kReducedCells.list(payload.get("sequenceEntries")).forEach(entry -> out.add(entry(entry)));
    } else if (CONDITIONAL.contains(type)) {
      P4kReducedCells.list(payload.get("conditionalWeaponActions"))
          .forEach(entry -> out.add(entry(entry)));
      out.add(P4kReducedCells.integer(payload.get("defaultWeaponAction")));
    } else if (WRAPPING.contains(type)) {
      out.add(P4kReducedCells.integer(payload.get(WEAPON_ACTION)));
    }
    return out;
  }

  /**
   * Reads a child entry written as an index or as an object naming the index.
   *
   * @param entry the entry
   * @return the index, or {@code null}
   */
  @Nullable
  private static Integer entry(@NotNull JsonNode entry) {
    return entry.isObject()
        ? P4kReducedCells.integer(entry.get(WEAPON_ACTION))
        : P4kReducedCells.integer(entry);
  }

  /**
   * Returns the kind of the node at an index.
   *
   * @param index the index, or {@code null}
   * @return the kind, or {@code null} for no index, one out of range and a kind without a type
   */
  @Nullable
  private JsonNode kind(@Nullable Integer index) {
    if (index == null || isBeyondNodes(index)) {
      return null;
    }
    JsonNode kind = P4kReducedCells.value(nodes.get(index).get("kind"));
    return kind.isObject() && P4kReducedCells.text(kind.get(TYPE)) != null ? kind : null;
  }

  private boolean isBeyondNodes(@Nullable Integer index) {
    return index != null && (index < 0 || index >= nodes.size());
  }

  /**
   * Returns the type of a node's kind.
   *
   * @param kind the kind
   * @return the type
   */
  @NotNull
  private static String type(@NotNull JsonNode kind) {
    return Objects.requireNonNull(P4kReducedCells.text(kind.get(TYPE)));
  }
}
