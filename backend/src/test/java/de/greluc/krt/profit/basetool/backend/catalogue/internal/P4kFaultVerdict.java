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

import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Effect;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kModelDiff.Change;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStoredRows.Difference;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ObjectNode;

/** Tells whether an import did with bad values what it may do with them (REQ-P4K-003). */
final class P4kFaultVerdict {

  /** What separates the names in a path and in a report field. */
  private static final Pattern SEPARATOR = Pattern.compile("[^A-Za-z0-9_]+");

  /** What a column name begins with besides the name of the value. */
  private static final Pattern PREFIX = Pattern.compile("^(wiki|p4k)_");

  /** A number as Java, JSON and the database print it. */
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?(e[+-]?\\d+)?");

  /** What a name ends with besides what it names. */
  private static final Pattern SUFFIX = Pattern.compile("(?<=.)(id|guid)?s?$");

  /** The place of a row, as opposed to what is in it. */
  private static final Pattern ROW = Pattern.compile("[^\\[]+\\[]");

  /** How many names of a path one report field may join. */
  private static final int JOINED = 4;

  /**
   * The report fields and columns that are not named like the value of the export, such as the
   * editability of a port, which is reported as {@code mountFlags.editability} (REQ-P4K-040).
   */
  private static final Map<String, Set<String>> ALIASES =
      Map.ofEntries(
          Map.entry("requirement_groups", Set.of("tiers", "ingredients", "gameplay_properties")),
          Map.entry("dismantle_efficiency", Set.of("efficiency", "dismantle")),
          Map.entry("dismantle_returns", Set.of("dismantle_excluded_resources", "dismantle")),
          Map.entry("dismantle_time_seconds", Set.of("time_seconds", "dismantle")),
          Map.entry("p4k_grade_raw", Set.of("grade")),
          Map.entry("abbreviation", Set.of("code")),
          Map.entry("freight_scu", Set.of("cargo_scu")),
          Map.entry("description_en", Set.of("description")),
          Map.entry("p4k_subtype_uuid", Set.of("subtype_guid")),
          Map.entry("category_id", Set.of("type_guid")),
          Map.entry("refined_material_id", Set.of("refined_subtype_guid")),
          Map.entry("density_g_per_cc", Set.of("density_grams_per_cubic_centimetre")),
          Map.entry("health", Set.of("hull_health")),
          Map.entry("scu", Set.of("scu_complete")),
          Map.entry("crew_max", Set.of("crew_size")),
          Map.entry("size_class", Set.of("size")),
          Map.entry("insurance_ship_class_name", Set.of("ship_entity_class_name")),
          Map.entry("insurance_claim_minutes", Set.of("base_wait_time_minutes")),
          Map.entry("insurance_mandatory_claim_minutes", Set.of("mandatory_wait_time_minutes")),
          Map.entry("reaction", Set.of("reaction_type")),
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
          Map.entry("wiki_type", Set.of("item_type")),
          Map.entry("mount_editability", Set.of("editability")));

  /**
   * The columns, and places within one, that hold what the import derives from the values of the
   * export.
   */
  private static final Set<String> DERIVED =
      Set.of(
          "blueprint_ingredient.min_quality",
          "blueprint_ingredient.quantity_scu",
          "blueprint_ingredient.quantity_units",
          "game_item_cargo_grid.container_scu",
          "game_item_default_mount.fixed_mounts",
          "game_item_fact.fact",
          "game_item_fact.fact_value",
          "game_item_fact.game_item_id",
          "game_item_loadout_port.types",
          "game_item_port.types",
          "game_item_stat.base_value",
          "game_item_unstated_draw.coolant",
          "game_item_unstated_draw.power",
          "game_item_weapon_mode.damage_per_pellet",
          "game_item_weapon_mode.damage_per_second",
          "game_item_weapon_mode.details.damagePerPellet",
          "ship_type.cargo_container_scu",
          "ship_type_loadout_port.types");

  /** The returns of a dismantle, a share of each cost without the excluded materials. */
  private static final String RETURNS = "blueprint_dismantle_return";

  /** The amount of a return. */
  private static final String RETURNED_AMOUNT = "quantity_scu";

  /** The excluded materials, which decide which returns there are. */
  private static final String EXCLUDED =
      "configurations.craftingGlobal.rows[].dismantleBlacklistResources";

  /** The two values whose product is the amount of a return. */
  private static final Pattern FACTORS =
      Pattern.compile(
          "configurations\\.blueprintTiers\\.rows\\[]\\.costs\\[]\\.meaning\\.quantityScu"
              + "|definitions\\.dismantleProcesses\\.rows\\[]\\..*\\.efficiency(=.*)?");

  /** The mounts of a vehicle flagged editable, added up where a vehicle is stated twice. */
  private static final String SUM = "game_item_default_mount.editable_mounts";

  /** The mounts one row of a vehicle adds to it (REQ-P4K-084). */
  private static final String SUMMAND = "items[].defaultMountEditability=.byVehicle[].editable";

  /** The columns that hold a list the export states as one text, which another one replaces. */
  private static final Set<String> TEXT_LISTS = Set.of("game_item_tags.tags");

  /** The column that hides an item nobody can get, which only a value the export states may do. */
  private static final String HIDDEN = "game_item.p4k_hidden_at";

  /** The kind of a weapon's mode. */
  private static final String MODE_KIND = "game_item_weapon_mode.mode_kind";

  /** The fire rate of a mode, which a charged one states none of and any other one of its shot. */
  private static final String FIRE_RATE = "game_item_weapon_mode.fire_rate";

  /**
   * A value the import stores for one of the export that it cannot store as it stands.
   *
   * @param column the table and the column
   * @param place the place of the value in the export
   * @param forNone whether it stands for no value there, not for one the export states
   * @param value what is stored for it, as the database prints it
   */
  private record Substitute(
      @NotNull String column, @NotNull String place, boolean forNone, @NotNull String value) {

    private boolean isFor(@NotNull Case one) {
      return place.equals(one.place()) && forNone == one.fault().states().isEmpty();
    }
  }

  /**
   * The substitutes: a weapon's mode that names no node, or one without a kind or whose kind names
   * no type, is one of no known kind (REQ-P4K-030), and a quality beyond the range is cut to it
   * (REQ-DATA-023).
   */
  private static final List<Substitute> SUBSTITUTES =
      List.of(
          kindOfMode("fireActions=[]"),
          kindOfMode("actionNodes[].kind"),
          kindOfMode("actionNodes[].kind="),
          kindOfMode("actionNodes[].kind=.type"),
          new Substitute(
              "blueprint_requirement_modifier.quality_min",
              "configurations.blueprintTiers.rows[].costs[].context.modifiers[].ranges[].startQuality",
              false,
              "1000.0"));

  /** The cargo totals of a ship's roles, each read of a complete role only (REQ-P4K-031). */
  private static final Set<String> ROLE_TOTALS =
      Set.of(
          "projections.shipBaseFacts.rows[].cargo.crafting.scu",
          "projections.shipBaseFacts.rows[].cargo.freight.scu",
          "projections.shipBaseFacts.rows[].cargo.mining.scu");

  /**
   * The parts of the model that are stored nowhere, so that nobody is told of them (REQ-P4K-003).
   */
  private static final Pattern NOWHERE = Pattern.compile("\\.(recordPath|containers|entityName)$");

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
          EXCLUDED);

  /** The faults every cell of a stat source can have, whether or not a stat is read from it. */
  private static final Set<String> OF_ANY_CELL =
      Set.of("missing", "unreadable", "absent", "encrypted");

  /**
   * The places the reader reads but passes over what is wrong with: whether a link has a target,
   * which its GUID tells; the GUID of an ammunition, which is linked by its index; and a further
   * entry beside the costs or the components, which are told apart by what they hold.
   */
  private static final Pattern PASSED_OVER =
      Pattern.compile(
          ".*=\\.status|definitions\\.ammoDefinitions\\.rows\\[]\\.guid"
              + "|.*\\.manufacturer(\\.value|=\\.value=?)\\.status"
              + "|configurations\\.blueprintTiers\\.rows\\[]\\.costs"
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
        .filter(one -> !(ROLE_TOTALS.contains(one.place()) && one.fault().isForNothing()))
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
   * @param root the valid catalogue
   * @param cases the bad values, which may all do the same
   * @param reported what only this import reports
   * @param differences what the import changed
   * @return what it must not do, one line each
   */
  @NotNull
  static List<String> forbidden(
      @NotNull ObjectNode root,
      @NotNull List<Case> cases,
      @NotNull Collection<P4kImportChange> reported,
      @NotNull List<Difference> differences) {
    return differences.stream()
        .filter(difference ->
            switch (cases.getFirst().effect()) {
              case KEEPS, KEEPS_UNTOLD -> true;
              case MAY_RENAME -> false;
              case MAY_REPLACE -> statesOther(root, difference, cases, true);
              case MAY_BE_UNKNOWN ->
                  difference.gone() > difference.come()
                      || statesOther(root, difference, cases, false)
                      || !difference.emptied().stream()
                          .allMatch(column -> isToldEmpty(column, difference, cases, reported));
            })
        .map(Difference::toString)
        .toList();
  }

  /**
   * Whether another list replaces the one of a column or the report names a fault that may have
   * emptied it: one of a value the column is named like, or any for a column the import derives.
   */
  private static boolean isToldEmpty(
      @NotNull String column,
      @NotNull Difference difference,
      @NotNull List<Case> cases,
      @NotNull Collection<P4kImportChange> reported) {
    return TEXT_LISTS.contains(difference.table() + "." + column)
            && difference.stated().containsKey(column)
        || suspects(column, difference, cases)
            .anyMatch(one -> reported.stream().anyMatch(row -> names(row, one)));
  }

  /** The faults that may have emptied a column. */
  @NotNull
  private static Stream<Case> suspects(
      @NotNull String column, @NotNull Difference difference, @NotNull List<Case> cases) {
    return cases.stream()
        .filter(one -> isDerived(difference.table(), column, one) || isField(column, one));
  }

  /**
   * Whether an import may try a fault with no other one: it allows a value the fault does not
   * state, which must not cover for another fault. Such are the returns of a dismantle, a
   * substitute and a sum without one of its parts.
   *
   * @param one the fault
   * @return {@code true} when it allows such a value
   */
  static boolean standsAlone(@NotNull Case one) {
    return !one.keeps()
        && (isDerived(RETURNS, RETURNED_AMOUNT, one)
            || isSummandLeftOut(one)
            || SUBSTITUTES.stream().anyMatch(it -> it.isFor(one)));
  }

  private static boolean isSummandLeftOut(@NotNull Case one) {
    return SUMMAND.equals(one.place()) && one.fault().states().isEmpty();
  }

  /** Whether the import derives a column, or a place within one, from what a fault changes. */
  private static boolean isDerived(
      @NotNull String table, @NotNull String place, @NotNull Case one) {
    if (RETURNS.equals(table)) {
      return one.place().startsWith(EXCLUDED)
          || RETURNED_AMOUNT.equals(place) && FACTORS.matcher(one.place()).matches();
    }
    String column = table + "." + place;
    if (FIRE_RATE.equals(column) && decidesModeKind(one)) {
      return true;
    }
    return DERIVED.stream()
        .anyMatch(derived -> column.equals(derived) || column.startsWith(derived + "."));
  }

  /**
   * Notes the faults of an import whose report or whose emptied columns may stand for another one:
   * those no row names alone.
   *
   * @param cases the bad values, which may all do the same
   * @param reported what only this import reports
   * @param differences what the import changed
   * @param doubts receives the faults, each with those it may be taken for
   */
  static void doubt(
      @NotNull List<Case> cases,
      @NotNull Collection<P4kImportChange> reported,
      @NotNull List<Difference> differences,
      @NotNull P4kFaultDoubts doubts) {
    List<List<Case>> named =
        reported.stream()
            .map(row -> cases.stream().filter(one -> names(row, one)).toList())
            .filter(those -> !those.isEmpty())
            .toList();
    Set<Case> certain = Collections.newSetFromMap(new IdentityHashMap<>());
    named.stream().filter(those -> those.size() == 1).forEach(certain::addAll);
    switch (cases.getFirst().effect()) {
      case KEEPS, KEEPS_UNTOLD ->
          named.forEach(those ->
              those.stream()
                  .filter(one -> one.effect() == Effect.KEEPS && !certain.contains(one))
                  .forEach(one -> doubts.add(one, those)));
      case MAY_BE_UNKNOWN -> {
        Set<Case> known = Collections.newSetFromMap(new IdentityHashMap<>());
        named.forEach(known::addAll);
        for (Difference difference : differences) {
          for (String column : difference.emptied()) {
            List<Case> suspects = suspects(column, difference, cases).toList();
            List<Case> told = suspects.stream().filter(known::contains).toList();
            suspects.stream()
                .filter(one -> !certain.contains(one))
                .forEach(one -> doubts.add(one, told));
          }
        }
      }
      case MAY_REPLACE, MAY_RENAME -> {
        return;
      }
    }
  }

  /**
   * Whether a table holds a new value that none of the faults states and none derives from.
   *
   * @param root the valid catalogue
   * @param difference what the import changed of the table
   * @param cases the faults
   * @param hides whether an item may be hidden by them
   */
  private static boolean statesOther(
      @NotNull ObjectNode root,
      @NotNull Difference difference,
      @NotNull List<Case> cases,
      boolean hides) {
    Set<String> states =
        cases.stream()
            .flatMap(one -> one.fault().states().stream())
            .map(stated -> stated.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
    return difference.stated().entrySet().stream()
        .filter(column ->
            cases.stream().noneMatch(one -> isDerived(difference.table(), column.getKey(), one)))
        .filter(column -> !hides || !HIDDEN.equals(difference.table() + "." + column.getKey()))
        .anyMatch(column -> {
          Set<String> substitutes =
              substitutes(root, difference.table() + "." + column.getKey(), cases);
          return column.getValue().stream()
              .filter(value -> !substitutes.contains(value))
              .map(value -> value.toLowerCase(Locale.ROOT))
              .anyMatch(value -> states.stream().noneMatch(stated -> isStated(value, stated)));
        });
  }

  /** Whether a fault stands where the kind of a weapon's mode is read. */
  private static boolean decidesModeKind(@NotNull Case one) {
    return SUBSTITUTES.stream()
        .anyMatch(it -> MODE_KIND.equals(it.column()) && it.place().equals(one.place()));
  }

  @NotNull
  private static Substitute kindOfMode(@NotNull String place) {
    return new Substitute(
        MODE_KIND,
        "configurations.weaponActions.rows[]." + place,
        true,
        WeaponFireModeKind.OTHER.name());
  }

  /** What a column may hold for the values the faults state. */
  @NotNull
  private static Set<String> substitutes(
      @NotNull ObjectNode root, @NotNull String column, @NotNull List<Case> cases) {
    if (SUM.equals(column)) {
      return cases.stream()
          .filter(P4kFaultVerdict::isSummandLeftOut)
          .map(one -> P4kMountSum.without(root, one.pointer()))
          .collect(Collectors.toSet());
    }
    return SUBSTITUTES.stream()
        .filter(it -> it.column().equals(column))
        .filter(it -> cases.stream().anyMatch(it::isFor))
        .map(Substitute::value)
        .collect(Collectors.toSet());
  }

  /** Whether a stored value holds a stated one, a number in whatever form the database prints. */
  private static boolean isStated(@NotNull String value, @NotNull String stated) {
    return value.contains(stated)
        || NUMBER.matcher(value).matches()
            && NUMBER.matcher(stated).matches()
            && Double.parseDouble(value) == Double.parseDouble(stated);
  }

  /**
   * Whether a report row names a bad value: with the record and the field it belongs to, with a
   * record that uses it where it has none of its own, or with its dataset and the key it is.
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
    return (one.owners().isEmpty() || one.owners().contains(row.getGuid()))
        && (isLoadout || isField(String.valueOf(row.getFieldName()), one));
  }

  /** Whether a part of the path of a bad value or of what it changes is named like a field. */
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
