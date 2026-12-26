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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Effect;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kModelDiff.Change;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStoredRows.Difference;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** Tells whether an import did with bad values what it may do with them (REQ-P4K-003). */
final class P4kFaultVerdict {

  /** What separates the names in a path and in a report field. */
  private static final Pattern SEPARATOR = Pattern.compile("[^A-Za-z0-9_]+");

  /** What a column name begins with besides the name of the value. */
  private static final Pattern PREFIX = Pattern.compile("^(wiki|p4k)_");

  /** What a name ends with besides what it names. */
  private static final Pattern SUFFIX = Pattern.compile("(?<=.)(id|guid)?s?$");

  /** The place of a row, as opposed to what is in it. */
  private static final Pattern ROW = Pattern.compile("[^\\[]+\\[]");

  /** How many names of a path one report field may join. */
  private static final int JOINED = 4;

  /** The report fields that are not named like the value of the export. */
  private static final Map<String, Set<String>> ALIASES =
      Map.ofEntries(
          Map.entry("requirement_groups", Set.of("tiers", "ingredients", "gameplay_properties")),
          Map.entry("dismantle_efficiency", Set.of("efficiency", "dismantle")),
          Map.entry("dismantle_returns", Set.of("dismantle_excluded_resources", "dismantle")),
          Map.entry("dismantle_time_seconds", Set.of("time_seconds", "dismantle")),
          Map.entry("p4k_grade_raw", Set.of("grade")),
          Map.entry("abbreviation", Set.of("code")),
          Map.entry("offer_places", Set.of("locations")),
          Map.entry("offer_locality_guids", Set.of("offered_at")),
          Map.entry("location_name", Set.of("location")),
          Map.entry("faction_reputation_guid", Set.of("faction")),
          Map.entry("giver_faction_reputation_guid", Set.of("giver_faction")),
          Map.entry("guid", Set.of("sub_contract_guid")),
          Map.entry("largest_ship_size", Set.of("largest_ship_size_code")),
          Map.entry("is_available_by_default", Set.of("default_available")),
          Map.entry("star_system", Set.of("system")),
          Map.entry("position_x", Set.of("position")),
          Map.entry("position_y", Set.of("position")),
          Map.entry("position_z", Set.of("position")),
          Map.entry("quantum_destination", Set.of("destination")),
          Map.entry("tiers", Set.of("faction_tiers", "faction_reward_tiers")),
          Map.entry("wiki_type", Set.of("item_type")));

  /** The columns that hold what the import derives from the values of the export. */
  private static final Set<String> DERIVED =
      Set.of(
          "blueprint_dismantle_return.quantity_scu",
          "blueprint_ingredient.min_quality",
          "game_item_cargo_grid.container_scu",
          "game_item_default_mount.fixed_mounts",
          "game_item_fact.fact",
          "game_item_fact.fact_value",
          "game_item_fact.game_item_id",
          "game_item_loadout_port.types",
          "game_item_port.types",
          "game_item_stat.base_value",
          "game_item_weapon_mode.damage_per_pellet",
          "game_item_weapon_mode.damage_per_second",
          "ship_type.cargo_container_scu",
          "ship_type_loadout_port.types");

  /**
   * The parts of the model that are stored nowhere, so that nobody is told of them (REQ-P4K-003).
   */
  private static final Pattern NOWHERE =
      Pattern.compile("\\.(recordPath|ingredients|containers|entityName)$");

  /** The lists of links, whose empty entries name nothing and are not told of (REQ-P4K-003). */
  private static final Set<String> LINK_LISTS =
      Set.of(
          "definitions.factionReputations.rows[].allies",
          "definitions.factionReputations.rows[].enemies",
          "definitions.factionReputations.rows[].perkReputationRewardList",
          "definitions.factions.rows[].alliedFactions",
          "definitions.factions.rows[].enemyFactions",
          "definitions.reputationScopes.rows[].standingMap.standings",
          "definitions.resourceTypes.rows[].groupGuids",
          "definitions.starmapObjects.rows[].amenities",
          "configurations.craftingGlobal.rows[].dismantleBlacklistResources");

  /** The faults every cell of a stat source can have, whether or not a stat is read from it. */
  private static final Set<String> OF_ANY_CELL =
      Set.of("missing", "unreadable", "absent", "encrypted");

  /**
   * The places the reader reads but passes over what is wrong with: whether a link has a target,
   * which its GUID tells; the GUID of an ammunition, which is linked by its index; the volume of a
   * freight that is not known in full; and a further entry beside the costs or the components,
   * which are told apart by what they hold.
   */
  private static final Pattern PASSED_OVER =
      Pattern.compile(
          ".*=\\.status|definitions\\.ammoDefinitions\\.rows\\[]\\.guid"
              + "|.*\\.manufacturer(\\.value|=\\.value=?)\\.status"
              + "|configurations\\.blueprintTiers\\.rows\\[]\\.costs"
              + "|projections\\.shipBaseFacts\\.rows\\[]\\.cargo\\.freight\\.scu"
              + "|definitions\\.items\\.rows\\[]\\.components=?");

  /** The dataset of the loadouts, of which the first unusable field is told. */
  private static final String LOADOUTS = "loadouts";

  /** The code of a loadout one of whose issues nobody can read. */
  private static final String UNREADABLE_ISSUE = "unreadable";

  /** What a loadout itself says could not be read in full. */
  private static final Pattern LOADOUT_ISSUES = Pattern.compile("loadouts\\[]\\.issues.*");

  /** What names the owner of a loadout, which is told of with the loadout. */
  private static final Pattern LOADOUT_OWNER = Pattern.compile("\\.entity(Guid|Kind)$");

  /** What the datasets of the texts begin with; the records that name a text tell of it. */
  private static final String TEXTS = "texts.";

  /** Non-instantiable holder of static helpers. */
  private P4kFaultVerdict() {}

  /**
   * Lists the values the model must name as unreadable and does not, so that no import can report
   * them. The stamp of the pledges is no part of it: the import tells of each value it lacks.
   *
   * @param cases the bad values
   * @return the values no changed part of the model tells of
   */
  @NotNull
  static List<Case> untold(@NotNull List<Case> cases) {
    return cases.stream()
        .filter(one -> one.effect() == Effect.KEEPS && !isUntold(one))
        .filter(one -> !P4kPledgeSnapshot.DATASET.equals(one.place()))
        .filter(one -> one.changes().stream().noneMatch(change -> tells(change, one)))
        .toList();
  }

  /**
   * Lists the values of a wrong form the reader takes for the value it had, although it reads
   * others at the same place.
   *
   * @param readings what the reader makes of the faults
   * @return the faults no requirement lets it pass over
   */
  @NotNull
  static List<Case> overlooked(@NotNull P4kFaultReader.Readings readings) {
    Set<String> read =
        readings.cases().stream()
            .filter(one -> !OF_ANY_CELL.contains(one.fault().name()))
            .map(Case::place)
            .collect(Collectors.toSet());
    return readings.ignored().stream()
        .filter(one -> one.effect() == Effect.KEEPS && one.fault().states().isEmpty())
        .filter(one -> read.contains(one.place()) && !isLinkListEntry(one))
        .filter(one -> !PASSED_OVER.matcher(one.place()).matches())
        .toList();
  }

  /** Whether a changed part of the model is itself unreadable or names the bad value as such. */
  private static boolean tells(@NotNull Change change, @NotNull Case one) {
    return change.gap() == P4kGap.UNREADABLE
        || LOADOUTS.equals(one.dataset()) && tellsOfLoadout(change)
        || change.told().stream()
            .anyMatch(told ->
                told.equals(change.path())
                    || told.startsWith(one.dataset() + ".")
                    || isField(told, one));
  }

  private static boolean tellsOfLoadout(@NotNull Change change) {
    return !change.told().isEmpty()
        || change.value() == null && LOADOUT_OWNER.matcher(change.path()).find()
        || change.value() instanceof Collection<?> issues && issues.contains(UNREADABLE_ISSUE);
  }

  /**
   * Lists the values the report must name and does not.
   *
   * @param cases the bad values
   * @param reported what only this import reports
   * @return the values no row names with their own record and field
   */
  @NotNull
  static List<Case> unnamed(
      @NotNull List<Case> cases, @NotNull Collection<P4kImportChange> reported) {
    return cases.stream()
        .filter(one ->
            switch (one.effect()) {
              case KEEPS -> !isUntold(one);
              case KEEPS_UNTOLD, MAY_REPLACE, MAY_BE_UNKNOWN, MAY_RENAME -> false;
            })
        .filter(one -> reported.stream().noneMatch(row -> names(row, one)))
        .toList();
  }

  /** Whether a requirement lets an import pass over a bad value in silence. */
  private static boolean isUntold(@NotNull Case one) {
    return one.touched().stream().allMatch(part -> NOWHERE.matcher(part).find())
        || one.owners().isEmpty() && one.dataset().startsWith(TEXTS)
        || isLinkListEntry(one);
  }

  private static boolean isLinkListEntry(@NotNull Case one) {
    return one.fault().isEmptyEntry() && LINK_LISTS.contains(one.place().replace("=", ""));
  }

  /**
   * Lists the changes of the stored rows the bad values do not allow.
   *
   * @param cases the bad values, which may all do the same
   * @param reported what only this import reports
   * @param differences what the import changed
   * @return what it must not do, one line each
   */
  @NotNull
  static List<String> forbidden(
      @NotNull List<Case> cases,
      @NotNull Collection<P4kImportChange> reported,
      @NotNull List<Difference> differences) {
    return differences.stream()
        .filter(difference ->
            switch (cases.getFirst().effect()) {
              case KEEPS, KEEPS_UNTOLD -> true;
              case MAY_RENAME -> false;
              case MAY_REPLACE -> statesOther(difference, cases);
              case MAY_BE_UNKNOWN ->
                  difference.gone() > difference.come()
                      || statesOther(difference, cases)
                      || !difference.emptied().isEmpty()
                          && cases.stream()
                              .noneMatch(one -> reported.stream().anyMatch(row -> names(row, one)));
            })
        .map(Difference::toString)
        .toList();
  }

  /** Whether a table holds a new value that none of the faults states and none derives from. */
  private static boolean statesOther(@NotNull Difference difference, @NotNull List<Case> cases) {
    Set<String> states =
        cases.stream()
            .flatMap(one -> one.fault().states().stream())
            .map(stated -> stated.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
    return difference.stated().entrySet().stream()
        .filter(column -> !DERIVED.contains(difference.table() + "." + column.getKey()))
        .flatMap(column -> column.getValue().stream())
        .map(value -> value.toLowerCase(Locale.ROOT))
        .anyMatch(value -> states.stream().noneMatch(value::contains));
  }

  /**
   * Whether a report row names a bad value: with the record and the field it belongs to, or with
   * its dataset and the key it is.
   */
  private static boolean names(@NotNull P4kImportChange row, @NotNull Case one) {
    boolean isLoadout =
        row.getChangeType() == P4kChangeType.LOADOUT_ISSUES
            && LOADOUT_ISSUES.matcher(one.place()).matches();
    if (!isLoadout && row.getChangeType() != P4kChangeType.UNKNOWN_VALUE) {
      return false;
    }
    if (row.getGuid() == null) {
      return one.dataset().equals(row.getClassName())
          && (ROW.matcher(one.place()).matches()
              || one.dataset().equals(one.place())
              || isField(String.valueOf(row.getFieldName()), one));
    }
    return one.owners().contains(row.getGuid())
        && (isLoadout || isField(String.valueOf(row.getFieldName()), one));
  }

  private static boolean isField(@NotNull String field, @NotNull Case one) {
    List<String> told =
        Stream.concat(Stream.of(field), ALIASES.getOrDefault(field, Set.of()).stream())
            .flatMap(P4kFaultVerdict::names)
            .toList();
    return Stream.concat(Stream.of(one.place()), one.touched().stream())
        .flatMap(P4kFaultVerdict::names)
        .anyMatch(told::contains);
  }

  /** The names in a path or a report field and those joined from neighbours. */
  @NotNull
  private static Stream<String> names(@NotNull String path) {
    List<String> names =
        Arrays.stream(SEPARATOR.split(path))
            .map(name -> name.toLowerCase(Locale.ROOT))
            .map(name -> PREFIX.matcher(name).replaceFirst("").replace("_", ""))
            .filter(name -> !name.isEmpty())
            .toList();
    return IntStream.range(0, names.size())
        .boxed()
        .flatMap(first ->
            IntStream.rangeClosed(first + 1, Math.min(names.size(), first + JOINED))
                .mapToObj(end -> String.join("", names.subList(first, end))))
        .map(name -> SUFFIX.matcher(name).replaceFirst(""));
  }
}
