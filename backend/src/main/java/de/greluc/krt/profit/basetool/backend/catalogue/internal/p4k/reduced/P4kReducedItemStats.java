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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Collects the configuration rows an item's {@code stats} come from, keyed by their owner's GUID,
 * and builds the stat blocks of the version-2 contract from them (REQ-P4K-030). Of several rows for
 * one owner, ammunition record or resistance macro, the first counts.
 */
final class P4kReducedItemStats {

  /** The datasets this part reads. */
  static final Set<String> PATHS =
      Set.of(
          Paths.WEAPON_ACTIONS,
          Paths.AMMO_SELECTIONS,
          Paths.AMMO_DEFINITIONS,
          Paths.SHIELDS,
          Paths.QUANTUM_DRIVES,
          Paths.RESOURCE_COMPONENTS,
          Paths.SUIT_ARMOR,
          Paths.RESISTANCE_MACROS,
          Paths.CLOTHING,
          Paths.RADARS,
          Paths.MODIFIERS,
          Paths.DURABILITY);

  /** The only ammunition selection that states a weapon has no own ammunition. */
  private static final String NO_OWN_CONTAINER = "noAdmittedOwnContainer";

  /** The item type of a mining laser, which fires its mining beam and no ammunition. */
  private static final String MINING_LASER = "WeaponMining";

  /** The item type of a power plant. */
  private static final String POWER_PLANT = "PowerPlant";

  /** The item type of a cooler. */
  private static final String COOLER = "Cooler";

  /** The item type of a missile, whose health counts as a stat block. */
  private static final String MISSILE = "Missile";

  /** The field naming a configuration row's owner. */
  private static final String OWNER = "ownerGuid";

  /** The field of a tagged union holding its type. */
  private static final String TYPE = "type";

  private final Map<String, P4kReducedWeaponActions.Read> weapons = new HashMap<>();
  private final Map<String, AmmoSelection> ammoSelections = new HashMap<>();
  private final Map<Long, P4kItemStats.Ammo> ammoDefinitions = new HashMap<>();
  private final Map<String, P4kItemStats.Shield> shields = new HashMap<>();
  private final Map<String, P4kItemStats.QuantumDrive> quantumDrives = new HashMap<>();
  private final Map<String, Flows> flows = new HashMap<>();
  private final Map<String, Armor> armors = new HashMap<>();
  private final Map<String, P4kItemStats.Resistance> resistances = new HashMap<>();
  private final Map<String, P4kItemStats.Clothing> clothing = new HashMap<>();
  private final Map<String, P4kItemStats.Radar> radars = new HashMap<>();
  private final Map<String, Modifier> modifiers = new HashMap<>();
  private final Map<String, Double> health = new HashMap<>();

  /** The dataset paths of the stat sources. */
  static final class Paths {

    /** The weapon action graphs. */
    static final String WEAPON_ACTIONS = "configurations.weaponActions";

    /** The ammunition each projectile action fires. */
    static final String AMMO_SELECTIONS = "projections.weaponProjectileAmmoSelections";

    /** The ammunition records. */
    static final String AMMO_DEFINITIONS = "definitions.ammoDefinitions";

    /** The shield generators. */
    static final String SHIELDS = "configurations.shieldGenerators";

    /** The quantum drives. */
    static final String QUANTUM_DRIVES = "configurations.quantumDrives";

    /** The resource flows of power plants and coolers. */
    static final String RESOURCE_COMPONENTS = "configurations.resourceComponents";

    /** The suit armours. */
    static final String SUIT_ARMOR = "configurations.suitArmor";

    /** The damage resistance macros a suit armour links. */
    static final String RESISTANCE_MACROS = "definitions.damageResistanceMacros";

    /** The clothing resistances. */
    static final String CLOTHING = "configurations.clothing";

    /** The radars. */
    static final String RADARS = "configurations.itemRadars";

    /** The attachable modifiers. */
    static final String MODIFIERS = "configurations.attachableModifiers";

    /** The health of items. */
    static final String DURABILITY = "configurations.durability";

    /** Non-instantiable holder of constants. */
    private Paths() {}
  }

  /**
   * The ammunition selections of one weapon.
   *
   * @param ammoRecordIndex the record index of the first selected ammunition, or {@code null}
   * @param types the selection types of all its actions
   */
  private record AmmoSelection(@Nullable Long ammoRecordIndex, @NotNull Set<String> types) {}

  /**
   * The first generation flows of a resource component.
   *
   * @param power the first {@code Power} generation amount
   * @param coolant the first {@code Coolant} generation amount
   */
  private record Flows(@Nullable Double power, @Nullable Double coolant) {}

  /**
   * A suit armour.
   *
   * @param macroGuid the GUID of the linked damage resistance macro, or {@code null}
   */
  private record Armor(@Nullable String macroGuid) {}

  /**
   * An attachable modifier.
   *
   * @param salvage the first salvage modifier, or {@code null}
   * @param authored whether a modifier before it is authored, without values
   */
  private record Modifier(@Nullable P4kItemStats.Salvage salvage, boolean authored) {}

  /**
   * Takes one row of a stat source.
   *
   * @param path the dataset path, one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (Paths.AMMO_DEFINITIONS.equals(path)) {
      Long index = P4kReducedCells.whole(row.get("recordIndex"));
      if (index != null) {
        ammoDefinitions.computeIfAbsent(index, _ -> ammo(row));
      }
      return;
    }
    if (Paths.RESISTANCE_MACROS.equals(path)) {
      String guid = P4kReducedCells.text(P4kReducedCells.value(row.get("source")).get("guid"));
      if (guid != null) {
        resistances.computeIfAbsent(guid, _ -> resistance(row));
      }
      return;
    }
    String owner = P4kReducedCells.text(row.get(OWNER));
    if (owner == null) {
      return;
    }
    if (Paths.AMMO_SELECTIONS.equals(path)) {
      acceptAmmoSelection(owner, row);
      return;
    }
    switch (path) {
      case Paths.WEAPON_ACTIONS ->
          weapons.computeIfAbsent(owner, _ -> P4kReducedWeaponActions.read(row));
      case Paths.SHIELDS ->
          shields.computeIfAbsent(
              owner, _ -> new P4kItemStats.Shield(P4kReducedCells.number(row.get("maxHealth"))));
      case Paths.QUANTUM_DRIVES -> quantumDrives.computeIfAbsent(owner, _ -> quantumDrive(row));
      case Paths.RESOURCE_COMPONENTS ->
          flows.computeIfAbsent(
              owner, _ -> new Flows(firstFlow(row, "Power"), firstFlow(row, "Coolant")));
      case Paths.SUIT_ARMOR ->
          armors.computeIfAbsent(
              owner, _ -> new Armor(P4kReducedCells.link(row.get("damageResistance"))));
      case Paths.CLOTHING -> clothing.computeIfAbsent(owner, _ -> clothing(row));
      case Paths.RADARS -> radars.computeIfAbsent(owner, _ -> radar(row));
      case Paths.MODIFIERS -> modifiers.computeIfAbsent(owner, _ -> modifier(row));
      case Paths.DURABILITY -> {
        Double value = P4kReducedCells.number(row.get("health"));
        if (!health.containsKey(owner)) {
          health.put(owner, value);
        }
      }
      default -> throw new IllegalArgumentException("Not a stat source: " + path);
    }
  }

  /**
   * Builds the stat blocks of one item; health counts only for an item with another stat block.
   *
   * @param guid the item's GUID
   * @param itemType the item's type, or {@code null}
   * @return the stats, or {@code null} when the item has none
   */
  @Nullable
  P4kItemStats build(@NotNull String guid, @Nullable String itemType) {
    Set<P4kStatGap> gaps = EnumSet.noneOf(P4kStatGap.class);
    int blocks = 0;
    P4kItemStats.Weapon weapon = null;
    P4kItemStats.TractorBeam tractorBeam = null;
    P4kReducedWeaponActions.Read actions = weapons.get(guid);
    if (actions != null) {
      AmmoSelection selection = ammoSelections.get(guid);
      P4kItemStats.Ammo ammo =
          selection == null || selection.ammoRecordIndex() == null
              ? null
              : ammoDefinitions.get(selection.ammoRecordIndex());
      weapon = new P4kItemStats.Weapon(actions.fireActions(), ammo);
      if (ammo == null
          && !MINING_LASER.equalsIgnoreCase(itemType)
          && mayFireAmmunition(selection)) {
        gaps.add(P4kStatGap.WEAPON_AMMO);
      }
      tractorBeam = actions.tractorBeam();
      blocks++;
    }
    P4kItemStats.Shield shield = shields.get(guid);
    P4kItemStats.QuantumDrive quantumDrive = quantumDrives.get(guid);
    blocks += (shield == null ? 0 : 1) + (quantumDrive == null ? 0 : 1);
    Flows flow = flows.get(guid);
    P4kItemStats.PowerPlant powerPlant = null;
    if (POWER_PLANT.equalsIgnoreCase(itemType)) {
      powerPlant = new P4kItemStats.PowerPlant(flow == null ? null : flow.power());
      blocks++;
    }
    P4kItemStats.Cooler cooler = null;
    if (COOLER.equalsIgnoreCase(itemType)) {
      cooler = new P4kItemStats.Cooler(flow == null ? null : flow.coolant());
      blocks++;
    }
    Modifier modifier = modifiers.get(guid);
    if (modifier != null && modifier.authored()) {
      gaps.add(P4kStatGap.WEAPON_MODIFIER);
    }
    P4kItemStats.Radar radar = radars.get(guid);
    if (radar != null || modifier != null || MISSILE.equalsIgnoreCase(itemType)) {
      blocks++;
    }
    Double itemHealth = blocks > 0 ? health.get(guid) : null;
    P4kItemStats stats =
        new P4kItemStats(
            itemHealth,
            weapon,
            shield,
            quantumDrive,
            powerPlant,
            cooler,
            armor(guid),
            clothing.get(guid),
            radar,
            tractorBeam,
            modifier == null || modifier.salvage() == null
                ? null
                : new P4kItemStats.WeaponModifier(modifier.salvage()),
            gaps.isEmpty() ? null : Set.copyOf(gaps));
    return isEmpty(stats) ? null : stats;
  }

  /**
   * Records one ammunition selection of a weapon: every selection type, and the first selected
   * ammunition.
   *
   * @param owner the weapon's GUID
   * @param row the selection row
   */
  private void acceptAmmoSelection(@NotNull String owner, @NotNull JsonNode row) {
    JsonNode selection = P4kReducedCells.value(row.get("selection"));
    AmmoSelection known = ammoSelections.get(owner);
    Set<String> types = known == null ? new HashSet<>() : new HashSet<>(known.types());
    types.add(P4kReducedCells.text(selection.get(TYPE)));
    Long index = known == null ? null : known.ammoRecordIndex();
    if (index == null) {
      index = P4kReducedCells.whole(selection.get("ammoRecordIndex"));
    }
    ammoSelections.put(owner, new AmmoSelection(index, types));
  }

  /**
   * Whether a weapon without a selected ammunition may still fire one the catalogue does not link:
   * every weapon except one whose actions all state that it has no own ammunition.
   *
   * @param selection the weapon's ammunition selections, or {@code null} when it has none
   * @return {@code true} unless every selection is {@value #NO_OWN_CONTAINER}
   */
  private static boolean mayFireAmmunition(@Nullable AmmoSelection selection) {
    return selection == null
        || selection.types().stream().anyMatch(type -> !NO_OWN_CONTAINER.equals(type));
  }

  /**
   * Builds the armour block of an item from its link to a damage resistance macro.
   *
   * @param guid the item's GUID
   * @return the block, or {@code null} when the item has no suit armour
   */
  @Nullable
  private P4kItemStats.Armor armor(@NotNull String guid) {
    Armor armor = armors.get(guid);
    if (armor == null) {
      return null;
    }
    P4kItemStats.Resistance physical =
        armor.macroGuid() == null ? null : resistances.get(armor.macroGuid());
    return new P4kItemStats.Armor(
        physical == null ? null : new P4kItemStats.DamageResistance(physical));
  }

  /**
   * Reads the damage of one projectile from an ammunition row.
   *
   * @param row the {@code definitions.ammoDefinitions} row
   * @return the ammunition, with no damage for a projectile kind that states none
   */
  @NotNull
  private static P4kItemStats.Ammo ammo(@NotNull JsonNode row) {
    JsonNode kind = P4kReducedCells.field(row.get("projectileParams"), "kind");
    return new P4kItemStats.Ammo(
        P4kReducedWeaponActions.damage(P4kReducedCells.value(kind.get("value")).get("damage")));
  }

  /**
   * Reads the physical resistance of a damage resistance macro row.
   *
   * @param row the {@code definitions.damageResistanceMacros} row
   * @return the resistance
   */
  @NotNull
  private static P4kItemStats.Resistance resistance(@NotNull JsonNode row) {
    JsonNode physical =
        P4kReducedCells.field(P4kReducedCells.value(row.get("damageResistance")), "physical");
    return new P4kItemStats.Resistance(P4kReducedCells.number(physical.get("multiplier")));
  }

  /**
   * Reads a quantum drive row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.QuantumDrive quantumDrive(@NotNull JsonNode row) {
    return new P4kItemStats.QuantumDrive(
        P4kReducedCells.number(P4kReducedCells.field(row, "standard").get("driveSpeed")),
        P4kReducedCells.number(row.get("fuelRequirement")));
  }

  /**
   * Reads a clothing row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.Clothing clothing(@NotNull JsonNode row) {
    JsonNode temperature = P4kReducedCells.field(row, "temperatureResistance");
    JsonNode radiation = P4kReducedCells.field(row, "radiationResistance");
    return new P4kItemStats.Clothing(
        P4kReducedCells.number(temperature.get("minResistance")),
        P4kReducedCells.number(temperature.get("maxResistance")),
        P4kReducedCells.number(radiation.get("maximumRadiationCapacity")),
        P4kReducedCells.number(radiation.get("radiationDissipationRate")));
  }

  /**
   * Reads a radar row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.Radar radar(@NotNull JsonNode row) {
    JsonNode aimAssist = P4kReducedCells.field(row, "aimAssist");
    return new P4kItemStats.Radar(
        P4kReducedCells.number(aimAssist.get("distanceMinAssignment")),
        P4kReducedCells.number(aimAssist.get("distanceMaxAssignment")));
  }

  /**
   * Reads an attachable modifier row up to its first salvage modifier.
   *
   * @param row the row
   * @return the modifier
   */
  @NotNull
  private static Modifier modifier(@NotNull JsonNode row) {
    boolean authored = false;
    for (JsonNode modifier : P4kReducedCells.list(row.get("modifiers"))) {
      String type = P4kReducedCells.text(modifier.get(TYPE));
      if ("authored".equals(type)) {
        authored = true;
      } else if ("weapon".equals(type)) {
        JsonNode weaponModifier =
            P4kReducedCells.field(P4kReducedCells.value(modifier.get("value")), "weaponModifier");
        JsonNode salvage =
            P4kReducedCells.field(
                P4kReducedCells.field(weaponModifier, "weaponStats"), "salvageModifier");
        if (salvage.isObject()) {
          return new Modifier(
              new P4kItemStats.Salvage(
                  P4kReducedCells.number(salvage.get("radiusMultiplier")),
                  P4kReducedCells.number(salvage.get("salvageSpeedMultiplier")),
                  P4kReducedCells.number(salvage.get("extractionEfficiency"))),
              authored);
        }
      }
    }
    return new Modifier(null, authored);
  }

  /**
   * Reads the amount of the first generation flow of one resource.
   *
   * @param row the resource component row
   * @param resource the resource, e.g. {@code Power}
   * @return the amount per second, or {@code null} when the first such flow states none or there is
   *     none
   */
  @Nullable
  private static Double firstFlow(@NotNull JsonNode row, @NotNull String resource) {
    for (JsonNode state : P4kReducedCells.list(row.get("states"))) {
      for (JsonNode delta : P4kReducedCells.list(state.get("deltas"))) {
        JsonNode generation = P4kReducedCells.field(delta, "generation");
        if (generation.isObject()
            && resource.equals(P4kReducedCells.text(generation.get("resource")))) {
          return amount(P4kReducedCells.field(generation, "resourceAmountPerSecond"));
        }
      }
    }
    return null;
  }

  /**
   * Reads the amount of a resource unit union: its first field besides the type tags.
   *
   * @param unit the union
   * @return the amount, or {@code null}
   */
  @Nullable
  private static Double amount(@NotNull JsonNode unit) {
    for (Map.Entry<String, JsonNode> field : unit.properties()) {
      if (!"sourceType".equals(field.getKey()) && !"kind".equals(field.getKey())) {
        return P4kReducedCells.number(field.getValue());
      }
    }
    return null;
  }

  /**
   * Whether stats carry nothing at all.
   *
   * @param stats the stats
   * @return {@code true} when every block is {@code null} and no gap is named
   */
  private static boolean isEmpty(@NotNull P4kItemStats stats) {
    return stats.health() == null
        && stats.weapon() == null
        && stats.shield() == null
        && stats.quantumDrive() == null
        && stats.powerPlant() == null
        && stats.cooler() == null
        && stats.armor() == null
        && stats.clothing() == null
        && stats.radar() == null
        && stats.tractorBeam() == null
        && stats.weaponModifier() == null
        && stats.gaps() == null;
  }
}
