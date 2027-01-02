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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.number;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * An item with a row in every dataset its item lists, stats, facts and resource values are built
 * from, for exports that cannot read one of its cells.
 *
 * <p>Its weapon has a rapid fire mode, a charged one, a conditional one with two rows of the
 * primary ammunition and one of the secondary, one without a combat base, a beam, three tools and a
 * sequence of one step. So its list holds a repeated key at its entries 2 and 3. Besides, it owns a
 * copy of the fixture's row in each of {@link #OWNED}, which no real item does all at once.
 */
final class P4kCellSpecimen {

  /** The record index of the first copy, above every record index of the fixture. */
  static final long FIRST_RECORD = 10_000_000;

  /** The record indexes a copy takes: the item's and those of its two ammunitions. */
  static final int RECORDS = 3;

  /** The ordinal of each of the item's components on the item. */
  static final int COMPONENT = 16;

  /** What the class name of every copy starts with. */
  static final String CLASS_NAME = "krt_specimen_";

  /** The item the {@code items} row and the definition are copied from. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  /** The combat bases. */
  private static final String BASES = "projections.weaponCombatBases";

  /** The ammunition selections. */
  private static final String SELECTIONS = "projections.weaponProjectileAmmoSelections";

  /** The ammunition records. */
  private static final String AMMUNITION = "definitions.ammoDefinitions";

  /** The resource components. */
  private static final String RESOURCES = "configurations.resourceComponents";

  /** The turret components. */
  private static final String TURRETS = "configurations.turretHealth";

  /** The datasets of which the item owns a copy of the fixture's first row. */
  private static final List<String> OWNED =
      List.of(
          "configurations.attachableModifiers",
          "configurations.clothing",
          "configurations.explosives",
          "configurations.ifcs",
          "configurations.itemRadars",
          "configurations.miningLasers",
          "configurations.quantumDrives",
          "configurations.resourceContainers",
          "configurations.shieldGenerators",
          "configurations.suitArmor",
          "configurations.vehicleArmor");

  /** The fields of the {@code items} row that state the item's tags. */
  private static final List<String> TAGS = List.of("/tags", "/requiredTags");

  /** The modifiers of a mining laser besides that of its filter. */
  private static final List<String> LASER_MODIFIERS =
      List.of(
          "laserInstability",
          "optimalChargeWindowSizeModifier",
          "optimalChargeWindowRateModifier",
          "resistanceModifier",
          "shatterdamageModifier",
          "clusterFactorModifier",
          "catastrophicChargeWindowRateModifier");

  /** The field naming the action a row belongs to. */
  private static final String ACTION = "actionSourceValueOrdinal";

  /** The field naming the ammunition of a combat base. */
  private static final String AMMUNITION_INDEX = "ammunitionRecordIndex";

  /** The field naming the ammunition of a selection. */
  private static final String SELECTED_INDEX = "ammoRecordIndex";

  /** The field naming a row's owner. */
  private static final String OWNER = "ownerGuid";

  /** The field holding the record index of a row's owner. */
  private static final String OWNER_RECORD = "ownerRecordIndex";

  /** The field holding a record's index. */
  private static final String RECORD = "recordIndex";

  /** The field holding a record's GUID. */
  private static final String GUID = "guid";

  /** The six damage channels. */
  private static final List<String> CHANNELS =
      List.of("physical", "energy", "distortion", "thermal", "biochemical", "stun");

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The specimen's rows by dataset. */
  private final Map<String, List<ObjectNode>> rows = new LinkedHashMap<>();

  /** Why the export does not give a cell's value. */
  enum Fault {
    /** The cell is in the state {@code unreadable}. */
    UNREADABLE {
      @Override
      void breakCell(@NotNull ObjectNode cell) {
        cell.put("state", "unreadable").putNull("value");
      }
    },

    /** The cell holds a value of a type no field of the catalogue has. */
    WRONG_TYPE {
      @Override
      void breakCell(@NotNull ObjectNode cell) {
        cell.put("state", "present").putObject("value").put("unexpected", true);
      }
    };

    /**
     * Takes the value from a cell.
     *
     * @param cell the cell
     */
    abstract void breakCell(@NotNull ObjectNode cell);
  }

  /**
   * One cell of the specimen the export cannot give.
   *
   * @param dataset the dataset
   * @param row the row's place among the specimen's rows of the dataset
   * @param pointer the cell's JSON Pointer in the row
   * @param fault why the export does not give it
   */
  record Cell(@NotNull String dataset, int row, @NotNull String pointer, @NotNull Fault fault) {

    /**
     * Whether a correction of an item's weapon, ports, health or mounts reaches the dataset.
     *
     * @return {@code false} for one of {@link #OWNED}
     */
    boolean isNearCorrections() {
      return !OWNED.contains(dataset);
    }

    @Override
    @NotNull
    public String toString() {
      return dataset + "[" + row + "]" + pointer + " " + fault;
    }
  }

  /** Builds the rows. */
  P4kCellSpecimen() {
    ObjectNode fixture = P4kTestCatalogues.tree();
    add(P4kReducedRecords.ITEMS, itemRow(fixture));
    add(
        P4kReducedRecords.ITEM_DEFINITIONS,
        P4kReducedRecords.row(fixture, P4kReducedRecords.ITEM_DEFINITIONS, GUID, SMG.toString()));
    add("configurations.durability", component("health", number(550)));
    add("configurations.itemPorts", ports());
    add(RESOURCES, resources(fixture));
    add("configurations.weaponActions", actions());
    add(BASES, base(0, "0", 1, "nominalBullet", object(bullet(800, 1, 13))));
    add(BASES, charge());
    add(
        BASES,
        base(
            1,
            "3",
            1,
            "burst",
            object(
                Stream.concat(
                        Stream.of("shotCount", cell("3"), "cooldownTime", number(0.3)),
                        Stream.of(bullet(900, 1, 13)))
                    .toArray(String[]::new))));
    add(BASES, base(2, "5", 1, "nominalBullet", object(bullet(300, 8, 5))));
    add(BASES, base(2, "6", 2, "nominalBullet", object(bullet(100, 1, 80))));
    add(BASES, base(2, "7", 1, "nominalBullet", object(bullet(450, 4, 5))));
    add(BASES, base(4, "9", null, "beam", null));
    add(BASES, base(5, "11", null, "beam", null));
    add(BASES, base(6, "12", null, "beam", null));
    add(BASES, base(7, "13", null, "beam", null));
    add(BASES, base(9, "15", 1, "nominalBullet", object(bullet(240, 1, 13))));
    for (String action : List.of("0", "3", "5", "7", "15")) {
      add(SELECTIONS, selection(action, "primary", 1));
    }
    add(SELECTIONS, selection("6", "secondary", 2));
    add(AMMUNITION, ammunition(1, 13));
    add(AMMUNITION, ammunition(2, 80));
    add(TURRETS, component("allowVehiclePilot", cell("true")));
    add(P4kReducedRecords.FACILITIES, cargoGrid(fixture));
    OWNED.forEach(
        dataset -> add(dataset, (ObjectNode) P4kReducedRecords.rows(fixture, dataset).get(0)));
    completeModifiers();
  }

  /** States each modifier of the item's mining laser and of what it does to a weapon it is on. */
  private void completeModifiers() {
    ObjectNode laser = rows.get("configurations.miningLasers").getFirst();
    laser.set(
        "miningLaserModifiers",
        json(
            cell(
                LASER_MODIFIERS.stream()
                    .map(modifier ->
                        quoted(modifier) + ":" + percent(LASER_MODIFIERS.indexOf(modifier)))
                    .collect(Collectors.joining(",", "{", "}")))));
    laser.set("filterParams", json(cell(object("filterModifier", percent(40)))));
    rows.get("configurations.attachableModifiers")
        .getFirst()
        .set("modifiers", json(cell(array(cell(weaponModifier())))));
  }

  @NotNull
  private static String percent(int change) {
    return cell(
        object("sourceType", text("FloatModifierMultiplicative"), "value", number(change + 5)));
  }

  @NotNull
  private static String weaponModifier() {
    String salvage =
        object(
            "radiusMultiplier",
            number(1.5),
            "salvageSpeedMultiplier",
            number(0.6),
            "extractionEfficiency",
            number(0.9));
    return object(
        "type",
        quoted("weapon"),
        "value",
        object(
            "weaponModifier",
            cell(object("weaponStats", cell(object("salvageModifier", cell(salvage)))))));
  }

  private void add(@NotNull String dataset, @NotNull ObjectNode row) {
    rows.computeIfAbsent(dataset, _ -> new ArrayList<>()).add(row);
  }

  /**
   * Lists the cells the item lists, stats, facts and resource values are read from.
   *
   * @param fault why the export does not give them
   * @return the cells of every row; of the item's own rows only its record index, mounts and tags
   */
  @NotNull
  List<Cell> cells(@NotNull Fault fault) {
    List<Cell> cells = new ArrayList<>();
    rows.forEach((dataset, list) -> {
      for (int row = 0; row < list.size(); row++) {
        List<String> pointers = new ArrayList<>();
        collect(list.get(row), "", pointers);
        for (String pointer : pointers) {
          if (!P4kReducedRecords.ITEM_DEFINITIONS.equals(dataset)
              && (!P4kReducedRecords.ITEMS.equals(dataset)
                  || pointer.equals("/" + RECORD)
                  || pointer.startsWith("/" + P4kDefaultMounts.FIELD)
                  || TAGS.stream().anyMatch(pointer::endsWith))) {
            cells.add(new Cell(dataset, row, pointer, fault));
          }
        }
      }
    });
    return cells;
  }

  private static void collect(
      @NotNull JsonNode node, @NotNull String pointer, @NotNull List<String> out) {
    if (node.isArray()) {
      IntStream.range(0, node.size())
          .forEach(index -> collect(node.get(index), pointer + "/" + index, out));
      return;
    }
    if (node.has("state") && node.has("containsEncryptedSource")) {
      out.add(pointer);
    }
    node.properties()
        .forEach(field -> collect(field.getValue(), pointer + "/" + field.getKey(), out));
  }

  /**
   * Adds a copy of the specimen to an export.
   *
   * @param root the envelope
   * @param guid the copy's GUID
   * @param record the copy's record index, the first of {@link #RECORDS}
   * @param unread the cells the export cannot read
   */
  void addTo(
      @NotNull ObjectNode root, @NotNull UUID guid, long record, @NotNull List<Cell> unread) {
    rows.forEach((dataset, list) -> {
      for (int row = 0; row < list.size(); row++) {
        ObjectNode copy = list.get(row).deepCopy();
        identify(copy, dataset, guid, record);
        for (Cell cell : unread) {
          if (cell.dataset().equals(dataset) && cell.row() == row) {
            cell.fault().breakCell((ObjectNode) copy.at(cell.pointer()));
          }
        }
        P4kReducedRecords.rows(root, dataset).add(copy);
      }
    });
  }

  private static void identify(
      @NotNull ObjectNode row, @NotNull String dataset, @NotNull UUID guid, long record) {
    if (AMMUNITION.equals(dataset)) {
      row.set(GUID, json(text(UUID.randomUUID().toString())));
      shift(row, RECORD, record);
      return;
    }
    if (row.has(OWNER)) {
      row.set(OWNER, json(text(guid.toString())));
      row.set(OWNER_RECORD, json(cell(Long.toString(record))));
      shift(row, AMMUNITION_INDEX, record);
      JsonNode selection = P4kReducedRecords.value(row.get("selection"));
      if (selection != null) {
        shift((ObjectNode) selection, SELECTED_INDEX, record);
      }
      return;
    }
    row.set(GUID, json(text(guid.toString())));
    row.set(RECORD, json(cell(Long.toString(record))));
    row.set("className", json(text(CLASS_NAME + record)));
  }

  private static void shift(@NotNull ObjectNode row, @NotNull String field, long by) {
    JsonNode index = P4kReducedRecords.value(row.get(field));
    if (index != null && index.isNumber()) {
      row.set(field, json(cell(Long.toString(index.longValue() + by))));
    }
  }

  @NotNull
  private static ObjectNode itemRow(@NotNull ObjectNode fixture) {
    ObjectNode row = P4kReducedRecords.item(fixture, SMG);
    P4kReducedRecords.attachment(fixture, SMG).set("requiredTags", json(text("krt_required")));
    row.set(
        P4kDefaultMounts.FIELD,
        json(
            cell(
                object(
                    "byVehicle",
                    array(
                        vehicle("28f22bb8-9f1c-4a46-9a39-20bcb1e5000e", 2, 1),
                        vehicle("db599a7a-7d25-4045-b770-c0c0ab3538e6", 1, 3),
                        vehicle("e379e38c-459a-4705-be7d-49a5f5d7a928", 4, 0),
                        vehicle("28f22bb8-9f1c-4a46-9a39-20bcb1e5000e", 1, 0))))));
    return row;
  }

  @NotNull
  private static String vehicle(@NotNull String guid, int editable, int fixed) {
    return object(
        "vehicleGuid",
        text(guid),
        "editable",
        cell(Integer.toString(editable)),
        "uneditable",
        cell(Integer.toString(fixed)));
  }

  @NotNull
  private static ObjectNode ports() {
    return component(
        "ports", cell(array(port(0, "Gun", 1, 3), port(1, "Rocket", 2, 2), port(2, "Gun", 3, 4))));
  }

  @NotNull
  private static String port(int ordinal, @NotNull String subType, int minSize, int maxSize) {
    String type = cell(object("type", text("WeaponGun"), "subTypes", cell(array(text(subType)))));
    return cell(
        object(
            "portOrdinal",
            cell(Integer.toString(ordinal)),
            "name",
            text("hardpoint_" + ordinal),
            "displayName",
            text("name:28:@item_Nameksar_smg_energy_01"),
            "restrictions",
            object(
                "types",
                cell(array(type)),
                "minSize",
                cell(Integer.toString(minSize)),
                "maxSize",
                cell(Integer.toString(maxSize)),
                "flags",
                text("invisible"),
                "portTags",
                text("offered" + ordinal),
                "requiredPortTags",
                text("needed" + ordinal))));
  }

  /**
   * Builds a resource component that is online and travels: the fixture cooler's online state,
   * generating coolant, and a copy of it that generates power. Online it also draws coolant in a
   * unit no amount of coolant is read in.
   *
   * @param fixture the fixture
   * @return the row
   */
  @NotNull
  private static ObjectNode resources(@NotNull ObjectNode fixture) {
    ObjectNode row =
        P4kReducedRecords.row(fixture, RESOURCES, OWNER, P4kTestCatalogues.COOLER.toString());
    JsonNode online = row.at("/states/value/0");
    ObjectNode travelling =
        (ObjectNode)
            MAPPER.readTree(
                online
                    .toString()
                    .replace("\"Online\"", "\"Travelling\"")
                    .replace("\"Power\"", "\"QuantumFuel\"")
                    .replace("\"Coolant\"", "\"Power\""));
    ((ArrayNode) row.at("/states/value")).add(travelling);
    ((ArrayNode) online.at("/value/deltas/value")).add(json(coolantDraw()));
    return row;
  }

  @NotNull
  private static String coolantDraw() {
    String amount = object("kind", quoted("centiResourceUnit"), "centiResourceUnits", cell("1"));
    return object(
        "kind",
        quoted("consumption"),
        "consumption",
        cell(object("resource", text("Coolant"), "resourceAmountPerSecond", cell(amount))));
  }

  @NotNull
  private static ObjectNode cargoGrid(@NotNull ObjectNode fixture) {
    double[] smallest = {1.25, 1.25, 1.25};
    double[] largest = {2.5, 2.5, 2.5};
    ObjectNode row =
        P4kReducedRecords.cargoGrid(fixture, SMG, COMPONENT, smallest, largest, largest);
    row.set("capacity", json(object("scu", number(8))));
    return row;
  }

  @NotNull
  private static ObjectNode actions() {
    String rate = "fireRate";
    return component(
        "fireActions",
        cell(
            Stream.of(0, 1, 4, 8, 9, 11, 12, 13, 10, 14)
                .map(index -> cell(index.toString()))
                .collect(Collectors.joining(",", "[", "]"))),
        "aimAction",
        cell("2"),
        "actionNodes",
        array(
            node("0", "rapid", spinning()),
            node("1", "charged", object("weaponAction", cell("3"))),
            node("2", "aim", object()),
            node("3", "burst", object(rate, cell("900"))),
            node(
                "4",
                "conditional",
                object(
                    "conditionalWeaponActions",
                    cell(array(cell("5"), cell("6"))),
                    "defaultWeaponAction",
                    cell("7"))),
            node("5", "rapid", object(rate, cell("300"))),
            node("6", "rapid", object(rate, cell("100"))),
            node("7", "rapid", object(rate, cell("450"))),
            node("8", "rapid", object(rate, cell("60"))),
            node("9", "beam", beam()),
            node("10", "tractorBeam", tractorBeam()),
            node(
                "11",
                "salvageRepair",
                object(
                    "maxHealthRepairRate",
                    number(20),
                    "maxDamageMapRepairRate",
                    number(0.4),
                    "materialEfficiency",
                    number(0.7))),
            node("12", "healingBeam", object("mSCUPerSec", number(3))),
            node("13", "gatheringBeam", object("collectionRate", number(1.1))),
            node("14", "sequence", sequence()),
            node("15", "rapid", object(rate, cell("240")))));
  }

  @NotNull
  private static String sequence() {
    String step =
        object(
            "weaponAction",
            cell("15"),
            "actionSourceValueOrdinal",
            text("15"),
            "delay",
            number(0.25),
            "unit",
            text("Seconds"),
            "repetitions",
            cell("2"));
    return object("mode", text("Looping"), "sequenceEntries", array(step));
  }

  @NotNull
  private static String spinning() {
    return object(
        "fireRate",
        cell("800"),
        "heatPerShot",
        number(12),
        "spinUpTime",
        number(0.5),
        "spinDownTime",
        number(1.5),
        "fireDuringSpinUp",
        cell("true"));
  }

  @NotNull
  private static String tractorBeam() {
    return object(
        "maxForce",
        number(900),
        "maxDistance",
        number(140),
        "fullStrengthDistance",
        number(110),
        "maxVolume",
        number(8));
  }

  @NotNull
  private static String node(@NotNull String action, @NotNull String type, @NotNull String value) {
    return object(
        "sourceValueOrdinal",
        text(action),
        "kind",
        cell(object("type", quoted(type), "value", value)));
  }

  @NotNull
  private static String beam() {
    return object(
        "hitType",
        text("ElectricArc"),
        "damagePerSecond",
        cell(object("type", quoted("channels"), "value", channels(1500))),
        "damagePerSecondUnit",
        quoted("damagePointsPerSecond"),
        "fullDamageRange",
        number(60),
        "fullDamageRangeUnit",
        quoted("metres"),
        "zeroDamageRange",
        number(180),
        "zeroDamageRangeUnit",
        quoted("metres"));
  }

  @NotNull
  private static ObjectNode charge() {
    return base(
        1,
        "1",
        null,
        "charge",
        object(
            ACTION,
            text("3"),
            "chargeTime",
            number(3),
            "cooldownTime",
            number(0.8),
            "maxChargeModifier",
            cell(object("damageMultiplier", number(1.2)))));
  }

  @NotNull
  private static ObjectNode base(
      int mode,
      @NotNull String action,
      @Nullable Integer ammunition,
      @NotNull String model,
      @Nullable String values) {
    return component(
        "modeIndex",
        cell(Integer.toString(mode)),
        ACTION,
        text(action),
        AMMUNITION_INDEX,
        ammunition == null ? P4kCells.ABSENT : cell(ammunition.toString()),
        "model",
        cell(
            values == null
                ? object("type", quoted(model))
                : object("type", quoted(model), "values", values)));
  }

  @NotNull
  private static String[] bullet(int rate, int pellets, int damage) {
    return new String[] {
      "fireRateRpm",
      cell(Integer.toString(rate)),
      "projectilesPerDischarge",
      cell(Integer.toString(pellets)),
      "launcherDamageMultiplier",
      number(1),
      "nominalFlightDistance",
      number(1200),
      "damage",
      cell(object("perProjectile", projectile(damage)))
    };
  }

  @NotNull
  private static ObjectNode selection(
      @NotNull String action, @NotNull String role, int ammunition) {
    return component(
        ACTION,
        text(action),
        "selection",
        cell(
            object(
                "type",
                quoted("selectedLinkedMagazine"),
                "role",
                text(role),
                SELECTED_INDEX,
                cell(Integer.toString(ammunition)))));
  }

  @NotNull
  private static ObjectNode ammunition(int index, int damage) {
    return json(
        object(
            GUID,
            text(SMG.toString()),
            RECORD,
            cell(Integer.toString(index)),
            "projectileParams",
            cell(
                object(
                    "kind",
                    object(
                        "type",
                        quoted("bullet"),
                        "value",
                        object(
                            "damage",
                            cell(object("type", quoted("info"), "value", projectile(damage))),
                            "penetrationParams",
                            cell(
                                object(
                                    "basePenetrationDistance",
                                    number(index),
                                    "nearRadius",
                                    number(0.5),
                                    "farRadius",
                                    number(5))),
                            "pierceabilityParams",
                            cell(object("maxPenetrationThickness", number(0.25))),
                            "damageDropParams",
                            cell(damageDrop())))))));
  }

  @NotNull
  private static String damageDrop() {
    return object(
        "damageDropMinDistance",
        cell(object("type", quoted("info"), "value", channels(100))),
        "damageDropPerMeter",
        cell(object("type", quoted("info"), "value", channels(2))),
        "damageDropMinDamage",
        cell(object("type", quoted("info"), "value", channels(10))));
  }

  @NotNull
  private static String projectile(int damage) {
    return object(
        "physical",
        number(1),
        "energy",
        number(damage),
        "distortion",
        number(0),
        "thermal",
        number(0),
        "biochemical",
        number(0),
        "stun",
        number(0));
  }

  @NotNull
  private static String channels(int damage) {
    return CHANNELS.stream()
        .map(channel -> quoted(channel) + ":" + number(damage))
        .collect(Collectors.joining(",", "{", "}"));
  }

  @NotNull
  private static ObjectNode component(@NotNull String... fields) {
    return P4kCells.component(SMG.toString(), COMPONENT, fields);
  }

  @NotNull
  private static String array(@NotNull String... elements) {
    return "[" + String.join(",", elements) + "]";
  }

  @NotNull
  private static String quoted(@NotNull String text) {
    return '"' + text + '"';
  }

  @NotNull
  private static ObjectNode json(@NotNull String text) {
    return (ObjectNode) MAPPER.readTree(text);
  }
}
