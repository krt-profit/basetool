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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the resource flow facts of a resource component row (REQ-P4K-111): what the component
 * consumes while {@code Online} and while {@code Travelling}, each resource in the unit the row
 * states it in, the smallest share of its power draw it works with while online, and its online
 * power ranges. Only consumption and conversion deltas consume; of several states of one name, and
 * of several deltas of one resource and unit in a state, the first counts. What a component
 * generates stays a blueprint stat.
 */
final class P4kReducedFlowFacts {

  /** The state of a switched-on component. */
  static final String ONLINE = "Online";

  /** The state of a quantum drive while it travels. */
  static final String TRAVELLING = "Travelling";

  /** The field of a resource component holding its states. */
  static final String STATES = "states";

  /** What the paths of a resource component's unusable values begin with. */
  private static final String COMPONENT = "resourceComponents.";

  /** The paths that tell the states apart. */
  private static final Set<String> STATE_KEYS = Set.of(STATES, STATES + ".name");

  /** The paths that tell which resource a state generates. */
  private static final Set<String> GENERATION_KEYS =
      Set.of(
          STATES,
          STATES + ".deltas",
          STATES + ".deltas.generation",
          STATES + ".deltas.generation.resource");

  /** The paths that tell which resource a state consumes. */
  private static final Set<String> CONSUMPTION_KEYS =
      Set.of(
          STATES,
          STATES + ".name",
          STATES + ".deltas",
          STATES + ".deltas.kind",
          STATES + ".deltas.consumption",
          STATES + ".deltas.consumption.resource");

  /** What the paths of what a delta consumes begin with. */
  private static final String CONSUMPTION = STATES + ".deltas.consumption.";

  /** The power resource. */
  static final String POWER = "Power";

  /** The coolant resource. */
  static final String COOLANT = "Coolant";

  /** The quantum fuel resource. */
  private static final String QUANTUM_FUEL = "QuantumFuel";

  /** The fuel resource. */
  private static final String FUEL = "Fuel";

  /** The delta kinds that consume a resource. */
  private static final Set<String> CONSUMING = Set.of("consumption", "conversion");

  /** The consumptions read, each by its state, resource and unit. */
  private static final List<Draw> DRAWS =
      List.of(
          new Draw(
              ONLINE, POWER, P4kReducedFlowUnit.SEGMENTS, GameItemFact.POWER_CONSUMPTION_SEGMENTS),
          new Draw(ONLINE, POWER, P4kReducedFlowUnit.STANDARD, GameItemFact.POWER_CONSUMPTION_SRU),
          new Draw(ONLINE, COOLANT, P4kReducedFlowUnit.STANDARD, GameItemFact.COOLANT_CONSUMPTION),
          new Draw(ONLINE, FUEL, P4kReducedFlowUnit.STANDARD, GameItemFact.FUEL_CONSUMPTION),
          new Draw(ONLINE, FUEL, P4kReducedFlowUnit.CENTI, GameItemFact.FUEL_CONSUMPTION_CENTI_SRU),
          new Draw(
              TRAVELLING,
              POWER,
              P4kReducedFlowUnit.SEGMENTS,
              GameItemFact.POWER_CONSUMPTION_TRAVELLING_SEGMENTS),
          new Draw(
              TRAVELLING,
              POWER,
              P4kReducedFlowUnit.STANDARD,
              GameItemFact.POWER_CONSUMPTION_TRAVELLING_SRU),
          new Draw(
              TRAVELLING,
              QUANTUM_FUEL,
              P4kReducedFlowUnit.STANDARD,
              GameItemFact.QUANTUM_FUEL_CONSUMPTION),
          new Draw(
              TRAVELLING,
              QUANTUM_FUEL,
              P4kReducedFlowUnit.MICRO,
              GameItemFact.QUANTUM_FUEL_CONSUMPTION_MICRO_SRU));

  /** The power ranges of the online state. */
  private static final List<Range> RANGES =
      List.of(
          new Range(
              "low", GameItemFact.POWER_RANGE_LOW_START, GameItemFact.POWER_RANGE_LOW_MODIFIER),
          new Range(
              "medium",
              GameItemFact.POWER_RANGE_MEDIUM_START,
              GameItemFact.POWER_RANGE_MEDIUM_MODIFIER),
          new Range(
              "high", GameItemFact.POWER_RANGE_HIGH_START, GameItemFact.POWER_RANGE_HIGH_MODIFIER));

  /**
   * One consumption read into a fact.
   *
   * @param state the state's name
   * @param resource the consumed resource
   * @param unit the unit the delta states the amount in
   * @param fact the fact the amount is stored as
   */
  private record Draw(
      @NotNull String state,
      @NotNull String resource,
      @NotNull P4kReducedFlowUnit unit,
      @NotNull GameItemFact fact) {}

  /**
   * One power range of the online state.
   *
   * @param name the range's field, e.g. {@code low}
   * @param start the fact of the power segment the range starts at
   * @param modifier the fact of the range's performance modifier
   */
  private record Range(
      @NotNull String name, @NotNull GameItemFact start, @NotNull GameItemFact modifier) {}

  /** Non-instantiable holder of static helpers. */
  private P4kReducedFlowFacts() {}

  /**
   * Reads the facts of a resource component row.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the finite values by fact, empty when the row states none
   */
  @NotNull
  static Map<GameItemFact, Double> read(@NotNull JsonNode row) {
    Map<GameItemFact, Double> values = new EnumMap<>(GameItemFact.class);
    Set<String> seen = new HashSet<>();
    for (JsonNode state : P4kReducedCells.list(row.get(STATES))) {
      String name = P4kReducedCells.text(state.get("name"));
      if (name == null || !(ONLINE.equals(name) || TRAVELLING.equals(name)) || !seen.add(name)) {
        continue;
      }
      values.putAll(consumptions(name, state));
      if (ONLINE.equals(name)) {
        readRanges(P4kReducedCells.field(state, "powerRanges"), values);
      }
    }
    return values;
  }

  /**
   * Reads what a component consumes in one state.
   *
   * @param name the state's name
   * @param state the state
   * @return the finite amounts by fact; two deltas of one fact count by the first alone
   */
  private static @NotNull Map<GameItemFact, Double> consumptions(
      @NotNull String name, @NotNull JsonNode state) {
    Map<GameItemFact, Double> values = new EnumMap<>(GameItemFact.class);
    Set<GameItemFact> taken = EnumSet.noneOf(GameItemFact.class);
    for (JsonNode delta : P4kReducedCells.list(state.get("deltas"))) {
      readConsumption(name, delta, values, taken);
    }
    return values;
  }

  /**
   * Tells whether a component draws a resource without a readable amount while online: its online
   * state consumes it in a form the import does not read, or it has no online state and another
   * state consumes it. A component whose states or consumed resources cannot be read counts as
   * drawing it.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @param resource the resource, e.g. {@code Power}
   * @return {@code false} for a component that states its draw or draws nothing
   */
  static boolean drawsUnstated(@NotNull JsonNode row, @NotNull String resource) {
    if (!unread(row, CONSUMPTION_KEYS::contains).isEmpty()) {
      return true;
    }
    boolean online = false;
    boolean drawnElsewhere = false;
    for (JsonNode state : P4kReducedCells.list(row.get(STATES))) {
      boolean consumed =
          P4kReducedCells.list(state.get("deltas")).stream()
              .anyMatch(delta -> consumes(delta, resource));
      if (ONLINE.equals(P4kReducedCells.text(state.get("name")))) {
        if (!online && consumed && !statesDraw(consumptions(ONLINE, state).keySet(), resource)) {
          return true;
        }
        online = true;
      } else {
        drawnElsewhere |= consumed;
      }
    }
    return !online && drawnElsewhere;
  }

  private static boolean consumes(@NotNull JsonNode delta, @NotNull String resource) {
    String kind = P4kReducedCells.text(delta.get("kind"));
    return kind != null
        && CONSUMING.contains(kind)
        && resource.equals(
            P4kReducedCells.text(P4kReducedCells.field(delta, "consumption").get("resource")));
  }

  private static boolean statesDraw(@NotNull Set<GameItemFact> read, @NotNull String resource) {
    return DRAWS.stream()
        .filter(draw -> draw.state().equals(ONLINE) && draw.resource().equals(resource))
        .map(Draw::fact)
        .anyMatch(read::contains);
  }

  /**
   * Lists what keeps the import from telling the states of a resource component apart.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the paths that cannot be read
   */
  @NotNull
  static Set<String> unreadStates(@NotNull JsonNode row) {
    return unread(row, STATE_KEYS::contains);
  }

  /**
   * Lists what keeps the import from telling which resources a component generates.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the paths that cannot be read
   */
  @NotNull
  static Set<String> unreadGeneration(@NotNull JsonNode row) {
    return unread(row, GENERATION_KEYS::contains);
  }

  /**
   * Lists what keeps the import from telling what a component draws: the resources or an amount.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @return the paths that cannot be read
   */
  @NotNull
  static Set<String> unreadDraws(@NotNull JsonNode row) {
    return unread(row, path -> CONSUMPTION_KEYS.contains(path) || path.startsWith(CONSUMPTION));
  }

  @NotNull
  private static Set<String> unread(@NotNull JsonNode row, @NotNull Predicate<String> asked) {
    JsonNode states = row.get(STATES);
    Set<String> paths =
        P4kReducedStatForms.unusable(P4kReducedItemStats.Paths.RESOURCE_COMPONENTS, row).stream()
            .filter(path -> path.startsWith(COMPONENT))
            .map(path -> path.substring(COMPONENT.length()))
            .filter(asked)
            .collect(Collectors.toCollection(TreeSet::new));
    if (P4kReducedCells.gap(states) == P4kGap.UNKNOWN) {
      paths.add(STATES);
    }
    return paths;
  }

  /**
   * Finds the first generation flow of one resource.
   *
   * @param row the {@code configurations.resourceComponents} row
   * @param resource the resource, e.g. {@code Power}
   * @return the cell of the flow's amount union, or {@code null} when nothing generates the
   *     resource
   */
  @Nullable
  static JsonNode generated(@NotNull JsonNode row, @NotNull String resource) {
    for (JsonNode state : P4kReducedCells.list(row.get(STATES))) {
      for (JsonNode delta : P4kReducedCells.list(state.get("deltas"))) {
        JsonNode generation = P4kReducedCells.field(delta, "generation");
        if (resource.equals(P4kReducedCells.text(generation.get("resource")))) {
          return generation.get("resourceAmountPerSecond");
        }
      }
    }
    return null;
  }

  /**
   * Reads what one delta consumes, and for the online state's first power draw its minimum
   * consumption fraction.
   *
   * @param state the state's name
   * @param delta the delta
   * @param values receives the values
   * @param taken the facts a delta before this one counted for
   */
  private static void readConsumption(
      @NotNull String state,
      @NotNull JsonNode delta,
      @NotNull Map<GameItemFact, Double> values,
      @NotNull Set<GameItemFact> taken) {
    String kind = P4kReducedCells.text(delta.get("kind"));
    if (kind == null || !CONSUMING.contains(kind)) {
      return;
    }
    JsonNode consumed = P4kReducedCells.field(delta, "consumption");
    String resource = P4kReducedCells.text(consumed.get("resource"));
    JsonNode amount = P4kReducedCells.field(consumed, "resourceAmountPerSecond");
    String unit = P4kReducedCells.text(amount.get("kind"));
    for (Draw draw : DRAWS) {
      if (draw.state().equals(state)
          && draw.resource().equals(resource)
          && draw.unit().getKind().equals(unit)) {
        Double value = P4kReducedCells.number(amount.get(draw.unit().getAmount()));
        take(draw.fact(), value, values, taken);
      }
    }
    if (ONLINE.equals(state) && POWER.equals(resource)) {
      take(
          GameItemFact.POWER_MIN_CONSUMPTION_FRACTION,
          P4kReducedCells.number(delta.get("minimumConsumptionFraction")),
          values,
          taken);
    }
  }

  /**
   * Counts the first value of a fact; a later one is ignored even when the first is not finite.
   *
   * @param fact the fact
   * @param value the value, or {@code null} when not finite
   * @param values receives the value
   * @param taken the facts already counted
   */
  private static void take(
      @NotNull GameItemFact fact,
      @Nullable Double value,
      @NotNull Map<GameItemFact, Double> values,
      @NotNull Set<GameItemFact> taken) {
    if (taken.add(fact) && value != null) {
      values.put(fact, value);
    }
  }

  /**
   * Reads the start and modifier of each power range.
   *
   * @param ranges the state's {@code powerRanges}
   * @param values receives the finite values
   */
  private static void readRanges(
      @NotNull JsonNode ranges, @NotNull Map<GameItemFact, Double> values) {
    for (Range range : RANGES) {
      JsonNode node = P4kReducedCells.field(ranges, range.name());
      put(range.start(), P4kReducedCells.number(node.get("start")), values);
      put(range.modifier(), P4kReducedCells.number(node.get("modifier")), values);
    }
  }

  /**
   * Stores a value when it is finite.
   *
   * @param fact the fact
   * @param value the value, or {@code null}
   * @param values receives the value
   */
  private static void put(
      @NotNull GameItemFact fact,
      @Nullable Double value,
      @NotNull Map<GameItemFact, Double> values) {
    if (value != null) {
      values.put(fact, value);
    }
  }
}
