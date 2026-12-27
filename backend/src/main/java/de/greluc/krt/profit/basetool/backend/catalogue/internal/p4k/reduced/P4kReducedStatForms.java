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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedItemStats.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * The forms the values of the stat sources have that the import reads (REQ-P4K-003). A value of
 * another form cannot be used, like a cell the catalogue cannot read. A field a row lacks leaves
 * its source untold; one an object in it lacks is not looked for.
 *
 * <p>A field path names the entries of a list by {@value #ENTRIES}: {@code states[].name}. The
 * parts a path leads through are objects and lists.
 */
final class P4kReducedStatForms {

  /** What a path names the entries of a list by. */
  private static final String ENTRIES = "[]";

  /** The damage types of a damage object. */
  private static final List<String> CHANNELS =
      List.of("physical", "energy", "distortion", "thermal", "biochemical", "stun");

  /** A text of digits. */
  private static final Pattern DIGITS = Pattern.compile("\\d+");

  /** The path of the payload of a weapon's action node. */
  private static final String ACTION = "actionNodes[].kind.value.";

  /** The path of the values of a combat base's model. */
  private static final String BASE = "model.values.";

  /** The path of the payload of an ammunition's projectile. */
  private static final String PROJECTILE = "projectileParams.kind.value.";

  /** The path of the payload of an attachable effect. */
  private static final String EFFECT = "modifiers[].value";

  /** The forms by dataset path. */
  @Unmodifiable private static final Map<String, Shape> DATASETS = datasets();

  /** What a value has to be. */
  private enum Form {
    /** An object. */
    OBJECT,

    /** A list. */
    LIST,

    /** A text. */
    TEXT,

    /** The place of an entry as a text of digits. */
    ORDINAL,

    /** A boolean. */
    FLAG,

    /** A number, also one that is not finite. */
    NUMBER,

    /** A whole number. */
    WHOLE,

    /** A whole number that fits an {@code int}. */
    INTEGER,

    /** The place of an action node, or an object that names it. */
    INTEGER_OR_OBJECT,

    /** A record link. */
    LINK;

    /**
     * Whether a value has this form.
     *
     * @param value the unwrapped value, which is stated
     * @return {@code true} when the import can use it
     */
    private boolean fits(@NotNull JsonNode value) {
      return switch (this) {
        case OBJECT -> value.isObject();
        case LIST -> value.isArray();
        case TEXT -> value.isString();
        case ORDINAL -> value.isString() && DIGITS.matcher(value.stringValue()).matches();
        case FLAG -> value.isBoolean();
        case NUMBER ->
            P4kReducedCells.number(value) != null || P4kReducedCells.isNonFiniteNumber(value);
        case WHOLE -> P4kReducedCells.whole(value) != null;
        case INTEGER -> P4kReducedCells.integer(value) != null;
        case INTEGER_OR_OBJECT -> value.isObject() || P4kReducedCells.integer(value) != null;
        case LINK -> !P4kReducedCells.isNoLink(value);
      };
    }
  }

  /** The form of a value and of what is in it. */
  private static final class Shape {

    /** The form of the value itself, {@code null} until one is known. */
    @Nullable private Form form;

    /** The words a text may be, {@code null} for any text. */
    @Nullable private Set<String> words;

    /** The shapes of the fields of an object. */
    private final Map<String, Shape> fields = new HashMap<>();

    /** The shape of the entries of a list. */
    @Nullable private Shape entries;

    /**
     * Gives the values at some paths a form.
     *
     * @param leaf the form
     * @param paths the paths below this value
     * @return this shape
     */
    @NotNull
    private Shape with(@NotNull Form leaf, @NotNull String... paths) {
      for (String path : paths) {
        at(path).form = leaf;
      }
      return this;
    }

    /**
     * Makes the values at some paths one of the words the Basetool knows.
     *
     * @param known the words
     * @param paths the paths below this value
     * @return this shape
     */
    @NotNull
    private Shape withWords(@NotNull Set<String> known, @NotNull String... paths) {
      for (String path : paths) {
        Shape word = at(path);
        word.form = Form.TEXT;
        word.words = known;
      }
      return this;
    }

    /** Whether a stated value has the form and is a word the Basetool knows. */
    private boolean fits(@NotNull JsonNode value) {
      return (form == null || form.fits(value))
          && (words == null || words.contains(value.stringValue()));
    }

    /**
     * Gives the values at some paths the form of a damage: a number per damage type, plain or as
     * the payload of a tagged union.
     *
     * @param paths the paths below this value
     * @return this shape
     */
    @NotNull
    private Shape withDamage(@NotNull String... paths) {
      for (String path : paths) {
        with(Form.TEXT, path + ".type");
        for (String channel : CHANNELS) {
          with(Form.NUMBER, path + "." + channel, path + ".value." + channel);
        }
      }
      return this;
    }

    /**
     * Finds the shape at a path, adding what is missing on the way.
     *
     * @param path the path below this value
     * @return the shape
     */
    @NotNull
    private Shape at(@NotNull String path) {
      Shape shape = this;
      for (String step : path.split("\\.", -1)) {
        boolean list = step.endsWith(ENTRIES);
        shape = shape.field(list ? step.substring(0, step.length() - ENTRIES.length()) : step);
        shape = list ? shape.entry() : shape;
      }
      return shape;
    }

    @NotNull
    private Shape field(@NotNull String name) {
      form = form == null ? Form.OBJECT : form;
      return fields.computeIfAbsent(name, _ -> new Shape());
    }

    @NotNull
    private Shape entry() {
      form = Form.LIST;
      if (entries == null) {
        entries = new Shape();
      }
      return entries;
    }

    /**
     * Whether an object has every field of this shape, stated or not.
     *
     * @param object the object
     * @return {@code false} when it lacks one
     */
    private boolean isWhole(@NotNull JsonNode object) {
      return fields.keySet().stream().allMatch(object::has);
    }

    /**
     * Collects the values of another form. An entry whose cell states no value is an empty place of
     * its list, a plain {@code null} is no entry.
     *
     * @param node the value as stored, or {@code null} for a field its object lacks
     * @param path the path of the value, without the marks of entries
     * @param found receives the paths
     */
    private void collect(
        @Nullable JsonNode node, @NotNull String path, @NotNull Set<String> found) {
      JsonNode value = P4kReducedCells.value(node);
      if (value.isMissingNode() || value.isNull()) {
        return;
      }
      if (!fits(value)) {
        if (found.stream().noneMatch(inner -> P4kReducedCells.isWithin(inner, path))) {
          found.add(path);
        }
        return;
      }
      if (entries != null) {
        for (JsonNode element : value.values()) {
          if (element.isNull()) {
            found.add(path);
          }
          entries.collect(element, path, found);
        }
      }
      fields.forEach((name, field) -> field.collect(value.get(name), path + '.' + name, found));
    }
  }

  /** Non-instantiable holder of static helpers. */
  private P4kReducedStatForms() {}

  /**
   * Lists the values of a row the import cannot use: the cells the catalogue cannot read, the
   * values of another form, the words nobody knows, the entries of a list that hold nothing, the
   * links to an action node the row does not have and a combat model the Basetool does not know.
   *
   * @param dataset the row's dataset path
   * @param row the row
   * @return the paths of the values, each below the dataset's own name and without list indexes
   */
  @NotNull
  static Set<String> unusable(@NotNull String dataset, @NotNull JsonNode row) {
    String name = dataset.substring(dataset.lastIndexOf('.') + 1);
    Set<String> found = P4kReducedCells.unreadable(row, name);
    Shape shape = DATASETS.get(dataset);
    if (shape != null) {
      shape.collect(row, name, found);
    }
    if (Paths.WEAPON_ACTIONS.equals(dataset)) {
      found.addAll(P4kReducedWeaponActions.linksToNoNode(row));
    }
    if (Paths.COMBAT_BASES.equals(dataset) && P4kReducedWeaponModes.isModelUnknown(row)) {
      found.add(name + ".model.type");
    }
    return found;
  }

  /**
   * Whether a row has every field the import reads, so that a value it does not give is none.
   *
   * @param dataset the row's dataset path
   * @param row the row
   * @return {@code false} when it lacks one
   */
  static boolean isWhole(@NotNull String dataset, @NotNull JsonNode row) {
    Shape shape = DATASETS.get(dataset);
    return shape == null || shape.isWhole(row);
  }

  @NotNull
  @Unmodifiable
  private static Map<String, Shape> datasets() {
    Map<String, Shape> datasets = new HashMap<>();
    datasets.put(Paths.WEAPON_ACTIONS, weaponActions());
    datasets.put(Paths.AMMO_SELECTIONS, ammunitionSelections());
    datasets.put(Paths.COMBAT_BASES, combatBases());
    datasets.put(Paths.AMMO_DEFINITIONS, ammunition());
    datasets.put(Paths.RESOURCE_COMPONENTS, resourceComponents());
    datasets.put(Paths.MODIFIERS, modifiers());
    datasets.put(Paths.SHIELDS, new Shape().with(Form.NUMBER, "maxHealth"));
    datasets.put(
        Paths.QUANTUM_DRIVES,
        new Shape().with(Form.NUMBER, "standard.driveSpeed", "fuelRequirement", "jumpRange"));
    datasets.put(Paths.SUIT_ARMOR, new Shape().with(Form.LINK, "damageResistance"));
    datasets.put(
        Paths.RESISTANCE_MACROS,
        new Shape().with(Form.NUMBER, "damageResistance.physical.multiplier"));
    datasets.put(
        Paths.CLOTHING,
        new Shape()
            .with(
                Form.NUMBER,
                "temperatureResistance.minResistance",
                "temperatureResistance.maxResistance",
                "radiationResistance.maximumRadiationCapacity",
                "radiationResistance.radiationDissipationRate"));
    datasets.put(
        Paths.RADARS,
        new Shape()
            .with(
                Form.NUMBER, "aimAssist.distanceMinAssignment", "aimAssist.distanceMaxAssignment"));
    datasets.put(Paths.DURABILITY, new Shape().with(Form.NUMBER, "health"));
    datasets.put(
        Paths.VEHICLE_ARMOR,
        new Shape().withWords(P4kReducedWords.DAMAGES, "damageMultiplier.kind"));
    P4kReducedItemFacts.numberPaths()
        .forEach((dataset, paths) ->
            datasets
                .computeIfAbsent(dataset, _ -> new Shape())
                .with(Form.NUMBER, paths.toArray(String[]::new)));
    return Map.copyOf(datasets);
  }

  @NotNull
  private static Shape weaponActions() {
    return new Shape()
        .with(Form.INTEGER, "componentOrdinal", "aimAction", "fireActions[]")
        .with(
            Form.INTEGER,
            ACTION + "weaponAction",
            ACTION + "weaponActions[]",
            ACTION + "defaultWeaponAction",
            ACTION + "sequenceEntries[].weaponAction",
            ACTION + "conditionalWeaponActions[].weaponAction")
        .with(
            Form.INTEGER_OR_OBJECT,
            ACTION + "sequenceEntries[]",
            ACTION + "conditionalWeaponActions[]")
        .with(
            Form.ORDINAL,
            "actionNodes[].sourceValueOrdinal",
            ACTION + "sequenceEntries[].actionSourceValueOrdinal")
        .withWords(P4kReducedWords.ACTIONS, "actionNodes[].kind.type")
        .with(Form.TEXT, ACTION + "hitType")
        .withWords(Set.of("damagePointsPerSecond"), ACTION + "damagePerSecondUnit")
        .withWords(Set.of("metres"), ACTION + "fullDamageRangeUnit", ACTION + "zeroDamageRangeUnit")
        .withDamage(ACTION + "damagePerSecond")
        .withWords(P4kReducedWords.BEAM_DAMAGES, ACTION + "damagePerSecond.type")
        .with(
            Form.NUMBER,
            ACTION + "damagePerSecond.value.damageTotal",
            ACTION + "fireRate",
            ACTION + "fullDamageRange",
            ACTION + "zeroDamageRange",
            ACTION + "heatPerShot",
            ACTION + "spinUpTime",
            ACTION + "spinDownTime")
        .with(Form.FLAG, ACTION + "fireDuringSpinUp")
        .with(
            Form.NUMBER,
            ACTION + "maxForce",
            ACTION + "maxDistance",
            ACTION + "fullStrengthDistance",
            ACTION + "maxVolume",
            ACTION + "maxHealthRepairRate",
            ACTION + "maxDamageMapRepairRate",
            ACTION + "materialEfficiency",
            ACTION + "mSCUPerSec",
            ACTION + "collectionRate");
  }

  @NotNull
  private static Shape ammunitionSelections() {
    return new Shape()
        .with(
            Form.TEXT,
            "selection.type",
            "selection.reason",
            "selection.defaultAttachments[].declaredContainer.type",
            "selection.unplacedAttachments[].reasons[]")
        .with(Form.ORDINAL, "actionSourceValueOrdinal")
        .withWords(P4kReducedWords.MAGAZINES, "selection.role")
        .with(
            Form.WHOLE,
            "selection.ammoRecordIndex",
            "selection.defaultAttachments[].ammoRecordIndex")
        .with(Form.FLAG, "selection.defaultAttachmentsComplete");
  }

  @NotNull
  private static Shape combatBases() {
    return new Shape()
        .with(Form.INTEGER, "modeIndex", "componentOrdinal")
        .with(Form.WHOLE, "ammunitionRecordIndex")
        .with(Form.TEXT, "model.type")
        .with(Form.ORDINAL, "actionSourceValueOrdinal", BASE + "actionSourceValueOrdinal")
        .with(Form.INTEGER, BASE + "projectilesPerDischarge", BASE + "shotCount")
        .with(
            Form.NUMBER,
            BASE + "fireRateRpm",
            BASE + "nominalFlightDistance",
            BASE + "cooldownTime",
            BASE + "chargeTime",
            BASE + "maxChargeModifier.damageMultiplier",
            BASE + "launcherDamageMultiplier")
        .withDamage(BASE + "damage.perProjectile")
        .with(Form.FLAG, BASE + "interpolateChargeBonus", BASE + "fireOnlyOnFullCharge");
  }

  @NotNull
  private static Shape ammunition() {
    return new Shape()
        .withDamage(
            PROJECTILE + "damage",
            PROJECTILE + "damageDropParams.damageDropMinDistance",
            PROJECTILE + "damageDropParams.damageDropPerMeter",
            PROJECTILE + "damageDropParams.damageDropMinDamage")
        .with(
            Form.NUMBER,
            PROJECTILE + "penetrationParams.basePenetrationDistance",
            PROJECTILE + "penetrationParams.nearRadius",
            PROJECTILE + "penetrationParams.farRadius",
            PROJECTILE + "pierceabilityParams.maxPenetrationThickness");
  }

  @NotNull
  private static Shape resourceComponents() {
    Shape component =
        new Shape()
            .with(Form.TEXT, "states[].name")
            .withWords(P4kReducedWords.DELTAS, "states[].deltas[].kind")
            .withWords(
                P4kReducedWords.RESOURCES,
                "states[].deltas[].consumption.resource",
                "states[].deltas[].generation.resource")
            .with(Form.NUMBER, "states[].deltas[].minimumConsumptionFraction");
    for (String flow : List.of("consumption", "generation")) {
      String amount = "states[].deltas[]." + flow + ".resourceAmountPerSecond.";
      component.withWords(P4kReducedWords.AMOUNTS, amount + "kind");
      for (P4kReducedFlowUnit unit : P4kReducedFlowUnit.values()) {
        component.with(Form.NUMBER, amount + unit.getAmount());
      }
    }
    for (String range : List.of("low", "medium", "high")) {
      component.with(
          Form.NUMBER,
          "states[].powerRanges." + range + ".start",
          "states[].powerRanges." + range + ".modifier");
    }
    return component;
  }

  /** An item-port traversal holds effects of the same shape in turn. */
  @NotNull
  private static Shape modifiers() {
    String salvage = EFFECT + ".weaponModifier.weaponStats.salvageModifier.";
    Shape modifiers =
        new Shape()
            .withWords(P4kReducedWords.EFFECTS, "modifiers[].type")
            .with(Form.TEXT, EFFECT + ".sourceType")
            .with(
                Form.NUMBER,
                salvage + "radiusMultiplier",
                salvage + "salvageSpeedMultiplier",
                salvage + "extractionEfficiency");
    modifiers.at(EFFECT).fields.put("modifiers", modifiers.at("modifiers"));
    return modifiers;
  }
}
