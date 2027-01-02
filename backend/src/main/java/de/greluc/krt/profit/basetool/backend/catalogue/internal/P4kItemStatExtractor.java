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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireAction;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the base value of every {@link BlueprintStatProperty} from a catalogue item's {@code stats}
 * by the p4kx contract's table "From a gameplay property to a stat field" (REQ-P4K-030, ADR-0342).
 *
 * <p>A missing, zero or non-finite value yields no entry, as for the SC Wiki. A property whose
 * source the catalogue names as a {@link P4kStatGap} and that has no value is unstated: its stored
 * value stays. Each value has the origin of the datasets it is read from (REQ-P4K-085).
 */
final class P4kItemStatExtractor {

  /** The {@code hitType} of a mining laser's mining beam, whose power is the laser's damage. */
  private static final String MINING_BEAM = "ElectricArc";

  /** The datasets a weapon's fire modes are built from. */
  private static final Set<P4kStatSource> FIRE_MODE_SOURCES =
      Set.of(
          P4kStatSource.WEAPON_ACTIONS,
          P4kStatSource.AMMO_SELECTIONS,
          P4kStatSource.COMBAT_BASES,
          P4kStatSource.AMMUNITION);

  /** Non-instantiable holder of static helpers. */
  private P4kItemStatExtractor() {}

  /**
   * What the stats of an item say about its base values.
   *
   * @param values property to base value
   * @param origins property to the origin of its value
   * @param unstated the properties whose stored value stays
   * @param cleared the properties without a value because a correction removes it
   */
  record Reading(
      @NotNull Map<BlueprintStatProperty, Double> values,
      @NotNull Map<BlueprintStatProperty, P4kValueOrigin> origins,
      @NotNull Set<BlueprintStatProperty> unstated,
      @NotNull Set<BlueprintStatProperty> cleared) {}

  /**
   * Reads the base values of an item. A property a correction reaches is stated by it, whatever the
   * catalogue cannot give beside it (REQ-P4K-092).
   *
   * @param corrected the item's corrected {@code stats}, may be {@code null}
   * @param corrections the corrections the run laid over the item
   * @return the reading
   */
  @NotNull
  static Reading read(@Nullable P4kItemStats corrected, @NotNull P4kRecordCorrections corrections) {
    P4kItemStats stats = corrected == null ? null : settled(corrected, corrections);
    Map<BlueprintStatProperty, Double> values = extract(stats);
    Reading reading =
        new Reading(
            values,
            origins(stats, values.keySet()),
            unstated(stats),
            EnumSet.noneOf(BlueprintStatProperty.class));
    if (stats == null) {
      return reading;
    }
    for (BlueprintStatProperty property : BlueprintStatProperty.values()) {
      Set<String> places = P4kItemStatPlaces.of(property);
      if (reading.values().containsKey(property) || places.stream().noneMatch(corrections::reach)) {
        continue;
      }
      Double value = valueOf(property, stats);
      if (value == null && places.stream().noneMatch(corrections::clear)) {
        continue;
      }
      reading.unstated().remove(property);
      if (BlueprintStatValues.isStored(value)) {
        reading.values().put(property, value);
        reading.origins().put(property, originOf(property, stats));
      } else {
        reading.cleared().add(property);
      }
    }
    return reading;
  }

  /**
   * Extracts the base values the stats carry.
   *
   * @param stats the item's {@code stats}, may be {@code null}
   * @return property to base value, without the properties the stats have no value for
   */
  @NotNull
  static Map<BlueprintStatProperty, Double> extract(@Nullable P4kItemStats stats) {
    Map<BlueprintStatProperty, Double> values = new EnumMap<>(BlueprintStatProperty.class);
    if (stats == null) {
      return values;
    }
    for (BlueprintStatProperty property : BlueprintStatProperty.values()) {
      Double value = stats.isUnreadable(sources(property)) ? null : valueOf(property, stats);
      if (BlueprintStatValues.isStored(value)) {
        values.put(property, value);
      }
    }
    return values;
  }

  /**
   * Reads the origin of each base value the stats carry: the strictest origin of the datasets the
   * value is read from (REQ-P4K-085).
   *
   * @param stats the item's {@code stats}, may be {@code null}
   * @param properties the properties the stats have a value for
   * @return property to origin, for exactly those properties
   */
  @NotNull
  private static Map<BlueprintStatProperty, P4kValueOrigin> origins(
      @Nullable P4kItemStats stats, @NotNull Set<BlueprintStatProperty> properties) {
    Map<BlueprintStatProperty, P4kValueOrigin> origins = new EnumMap<>(BlueprintStatProperty.class);
    if (stats == null) {
      return origins;
    }
    for (BlueprintStatProperty property : properties) {
      origins.put(property, originOf(property, stats));
    }
    return origins;
  }

  /**
   * Lists the properties the stats leave unstated: each property a gap of the stats covers that has
   * no value, and each one read from a dataset with a cell the catalogue cannot read.
   *
   * @param stats the item's {@code stats}, may be {@code null}
   * @return the unstated properties, empty when the stats name no gap
   */
  @NotNull
  static Set<BlueprintStatProperty> unstated(@Nullable P4kItemStats stats) {
    Set<BlueprintStatProperty> unstated = EnumSet.noneOf(BlueprintStatProperty.class);
    if (stats == null) {
      return unstated;
    }
    for (P4kStatGap gap : P4kStatGap.values()) {
      if (stats.lacks(gap)) {
        covered(gap).stream()
            .filter(property -> !BlueprintStatValues.isStored(valueOf(property, stats)))
            .forEach(unstated::add);
      }
    }
    for (BlueprintStatProperty property : BlueprintStatProperty.values()) {
      if (stats.isUnreadable(sources(property))) {
        unstated.add(property);
      }
    }
    return unstated;
  }

  /**
   * Whether the value a correction gives a property is certain: every source of the value can be
   * read, is stated completely or is corrected. Only a weapon's damage and fire rate have several.
   *
   * @param property the property a correction reaches
   * @param corrected the item's corrected stats
   * @param corrections the corrections of the item
   * @return {@code false} when an unreadable source could change the value
   */
  static boolean isKnown(
      @NotNull BlueprintStatProperty property,
      @NotNull P4kItemStats corrected,
      @NotNull P4kRecordCorrections corrections) {
    P4kItemStats stats = settled(corrected, corrections);
    if (property == BlueprintStatProperty.WEAPON_DAMAGE) {
      return isProjectileDamageKnown(stats, corrections)
          && (BlueprintStatValues.isStored(projectileDamage(stats)) || isBeamKnown(stats));
    }
    return property != BlueprintStatProperty.WEAPON_FIRE_RATE
        || isReadable(stats, P4kStatSource.WEAPON_ACTIONS)
        || fireActions(stats.weapon()).findFirst().map(FireAction::fireRate).isPresent();
  }

  /**
   * Completes each damage a correction replaces as a whole: a type it does not name is zero.
   *
   * @param stats the item's corrected stats
   * @param corrections the corrections of the item
   * @return the stats with the completed damages
   */
  @NotNull
  private static P4kItemStats settled(
      @NotNull P4kItemStats stats, @NotNull P4kRecordCorrections corrections) {
    P4kItemStats.Weapon weapon = stats.weapon();
    if (weapon == null) {
      return stats;
    }
    if (weapon.ammo() != null && corrections.replace(P4kItemStatPlaces.PROJECTILE_DAMAGE)) {
      weapon = weapon.withAmmo(new P4kItemStats.Ammo(completed(weapon.ammo().damage())));
    }
    if (weapon.fireActions() != null && corrections.replace(P4kItemStatPlaces.ACTION_DAMAGE)) {
      weapon =
          weapon.withFireActions(
              fireActions(weapon)
                  .map(action -> action.withDamagePerSecond(completed(action.damagePerSecond())))
                  .toList());
    }
    return stats.withWeapon(weapon);
  }

  @Nullable
  private static DamageByType completed(@Nullable DamageByType damage) {
    return damage != null && damage.statesAny() ? damage.withZeros() : damage;
  }

  private static boolean isProjectileDamageKnown(
      @NotNull P4kItemStats stats, @NotNull P4kRecordCorrections corrections) {
    if (corrections.replace(P4kItemStatPlaces.PROJECTILE_DAMAGE)) {
      return true;
    }
    P4kItemStats.Weapon weapon = stats.weapon();
    P4kItemStats.Ammo ammo = weapon == null ? null : weapon.ammo();
    return !stats.lacks(P4kStatGap.WEAPON_AMMO)
        && isReadable(stats, P4kStatSource.AMMO_SELECTIONS)
        && (isReadable(stats, P4kStatSource.AMMUNITION)
            || (ammo != null && isComplete(ammo.damage())));
  }

  private static boolean isBeamKnown(@NotNull P4kItemStats stats) {
    return isReadable(stats, P4kStatSource.WEAPON_ACTIONS)
        || fireActions(stats.weapon())
            .findFirst()
            .filter(action -> MINING_BEAM.equals(action.hitType()))
            .filter(action -> isComplete(action.damagePerSecond()))
            .isPresent();
  }

  private static boolean isReadable(@NotNull P4kItemStats stats, @NotNull P4kStatSource source) {
    return !stats.isUnreadable(EnumSet.of(source));
  }

  private static boolean isComplete(@Nullable DamageByType damage) {
    return damage != null
        && Stream.of(
                damage.physical(),
                damage.energy(),
                damage.distortion(),
                damage.thermal(),
                damage.biochemical(),
                damage.stun())
            .allMatch(Objects::nonNull);
  }

  /**
   * Reads a weapon's base values per fire mode and ammunition (ADR-0449).
   *
   * @param stats the item's {@code stats}, may be {@code null}
   * @return the entries in list order, empty when the stats hold no fire mode
   */
  @NotNull
  static List<FireMode> fireModes(@Nullable P4kItemStats stats) {
    P4kItemStats.Weapon weapon = stats == null ? null : stats.weapon();
    return weapon == null || weapon.fireModes() == null ? List.of() : weapon.fireModes();
  }

  /**
   * Whether the stats leave a weapon's fire modes unstated: the catalogue lacks the weapon's
   * ammunition or cannot read a cell the modes are built from, so the values of its modes are
   * unknown.
   *
   * @param stats the item's {@code stats}, may be {@code null}
   * @return {@code true} when the stats name the {@link P4kStatGap#WEAPON_AMMO} gap or one of the
   *     {@link #FIRE_MODE_SOURCES} is unreadable
   */
  static boolean fireModesUnstated(@Nullable P4kItemStats stats) {
    return stats != null
        && (stats.lacks(P4kStatGap.WEAPON_AMMO) || stats.isUnreadable(FIRE_MODE_SOURCES));
  }

  /**
   * Names the properties a stat source feeds.
   *
   * @param gap the stat source
   * @return the properties read from it
   */
  @NotNull
  private static Set<BlueprintStatProperty> covered(@NotNull P4kStatGap gap) {
    return switch (gap) {
      case WEAPON_AMMO -> EnumSet.of(BlueprintStatProperty.WEAPON_DAMAGE);
      case WEAPON_MODIFIER ->
          EnumSet.of(
              BlueprintStatProperty.HULL_SCRAPING_RADIUS,
              BlueprintStatProperty.HULL_SCRAPING_SPEED,
              BlueprintStatProperty.HULL_SCRAPING_EFFICIENCY);
    };
  }

  /**
   * Reads one property's base value from the field the contract's table names.
   *
   * @param property the blueprint stat
   * @param stats the item's stats
   * @return the base value, or {@code null} when the stats have none
   */
  @Nullable
  private static Double valueOf(
      @NotNull BlueprintStatProperty property, @NotNull P4kItemStats stats) {
    return switch (property) {
      case HEALTH_MAX_HEALTH -> stats.health();
      case WEAPON_DAMAGE -> weaponDamage(stats);
      case WEAPON_FIRE_RATE ->
          fireActions(stats.weapon())
              .map(FireAction::fireRate)
              .filter(Objects::nonNull)
              .findFirst()
              .orElse(null);
      case SHIELD_MAX_HEALTH -> field(stats.shield(), P4kItemStats.Shield::maxHealth);
      case POWER_GENERATION -> field(stats.powerPlant(), P4kItemStats.PowerPlant::powerOutput);
      case COOLANT_GENERATION -> field(stats.cooler(), P4kItemStats.Cooler::coolingRate);
      case QUANTUM_SPEED -> field(stats.quantumDrive(), P4kItemStats.QuantumDrive::driveSpeed);
      case QUANTUM_FUEL_REQUIREMENT ->
          field(stats.quantumDrive(), P4kItemStats.QuantumDrive::fuelRequirement);
      case RADAR_MIN_AIM_ASSIST_DISTANCE ->
          field(stats.radar(), P4kItemStats.Radar::aimAssistDistanceMin);
      case RADAR_MAX_AIM_ASSIST_DISTANCE ->
          field(stats.radar(), P4kItemStats.Radar::aimAssistDistanceMax);
      case TRACTOR_FORCE -> field(stats.tractorBeam(), P4kItemStats.TractorBeam::maxForce);
      case TRACTOR_MAX_DISTANCE ->
          field(stats.tractorBeam(), P4kItemStats.TractorBeam::maxDistance);
      case TRACTOR_FULL_STRENGTH_DISTANCE ->
          field(stats.tractorBeam(), P4kItemStats.TractorBeam::fullStrengthDistance);
      case TRACTOR_MAX_VOLUME -> field(stats.tractorBeam(), P4kItemStats.TractorBeam::maxVolume);
      case HULL_SCRAPING_RADIUS -> salvage(stats, P4kItemStats.Salvage::radiusMultiplier);
      case HULL_SCRAPING_SPEED -> salvage(stats, P4kItemStats.Salvage::salvageSpeedMultiplier);
      case HULL_SCRAPING_EFFICIENCY -> salvage(stats, P4kItemStats.Salvage::extractionEfficiency);
      case ARMOR_DAMAGE_MITIGATION -> BlueprintStatValues.mitigation(physicalMultiplier(stats));
      case ARMOR_TEMPERATURE_MIN ->
          field(stats.clothing(), P4kItemStats.Clothing::temperatureResistanceMin);
      case ARMOR_TEMPERATURE_MAX ->
          field(stats.clothing(), P4kItemStats.Clothing::temperatureResistanceMax);
      case ARMOR_RADIATION_CAPACITY ->
          field(stats.clothing(), P4kItemStats.Clothing::radiationCapacity);
      case ARMOR_RADIATION_DISSIPATION ->
          field(stats.clothing(), P4kItemStats.Clothing::radiationDissipationRate);
    };
  }

  /**
   * Reads the origin of one property's base value.
   *
   * @param property the blueprint stat
   * @param stats the item's stats, which carry the value
   * @return the strictest origin of the datasets the value is read from
   */
  @NotNull
  private static P4kValueOrigin originOf(
      @NotNull BlueprintStatProperty property, @NotNull P4kItemStats stats) {
    if (property != BlueprintStatProperty.WEAPON_DAMAGE) {
      return stats.originOf(sources(property));
    }
    return BlueprintStatValues.isStored(projectileDamage(stats))
        ? stats.originOf(P4kStatSource.AMMO_SELECTIONS, P4kStatSource.AMMUNITION)
        : stats.originOf(P4kStatSource.WEAPON_ACTIONS);
  }

  /**
   * Names the datasets that can feed a property.
   *
   * @param property the blueprint stat
   * @return the datasets
   */
  @NotNull
  private static Set<P4kStatSource> sources(@NotNull BlueprintStatProperty property) {
    return switch (property) {
      case HEALTH_MAX_HEALTH -> EnumSet.of(P4kStatSource.DURABILITY);
      case WEAPON_DAMAGE ->
          EnumSet.of(
              P4kStatSource.WEAPON_ACTIONS,
              P4kStatSource.AMMO_SELECTIONS,
              P4kStatSource.AMMUNITION);
      case WEAPON_FIRE_RATE,
          TRACTOR_FORCE,
          TRACTOR_MAX_DISTANCE,
          TRACTOR_FULL_STRENGTH_DISTANCE,
          TRACTOR_MAX_VOLUME ->
          EnumSet.of(P4kStatSource.WEAPON_ACTIONS);
      case SHIELD_MAX_HEALTH -> EnumSet.of(P4kStatSource.SHIELD);
      case POWER_GENERATION, COOLANT_GENERATION -> EnumSet.of(P4kStatSource.RESOURCE_FLOWS);
      case QUANTUM_SPEED, QUANTUM_FUEL_REQUIREMENT -> EnumSet.of(P4kStatSource.QUANTUM_DRIVE);
      case RADAR_MIN_AIM_ASSIST_DISTANCE, RADAR_MAX_AIM_ASSIST_DISTANCE ->
          EnumSet.of(P4kStatSource.RADAR);
      case HULL_SCRAPING_RADIUS, HULL_SCRAPING_SPEED, HULL_SCRAPING_EFFICIENCY ->
          EnumSet.of(P4kStatSource.MODIFIER);
      case ARMOR_DAMAGE_MITIGATION ->
          EnumSet.of(P4kStatSource.SUIT_ARMOR, P4kStatSource.DAMAGE_RESISTANCE);
      case ARMOR_TEMPERATURE_MIN,
          ARMOR_TEMPERATURE_MAX,
          ARMOR_RADIATION_CAPACITY,
          ARMOR_RADIATION_DISSIPATION ->
          EnumSet.of(P4kStatSource.CLOTHING);
    };
  }

  /**
   * Reads a weapon's damage: the damage of one projectile of a gun, else the power of a mining
   * laser's mining beam, each summed over the damage types. A weapon whose ammunition the stats
   * lack or state incompletely has no beam fallback, since its projectile would take precedence.
   *
   * @param stats the item's stats
   * @return the damage, or {@code null} when the stats state none
   */
  @Nullable
  private static Double weaponDamage(@NotNull P4kItemStats stats) {
    Double projectile = projectileDamage(stats);
    if (BlueprintStatValues.isStored(projectile)
        || stats.lacks(P4kStatGap.WEAPON_AMMO)
        || (projectile == null && statesProjectileDamage(stats))) {
      return projectile;
    }
    return fireActions(stats.weapon())
        .filter(action -> MINING_BEAM.equals(action.hitType()))
        .map(action -> total(action.damagePerSecond()))
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  /**
   * Reads the damage of one projectile of a weapon's ammunition, summed over the damage types.
   *
   * @param stats the item's stats
   * @return the damage, or {@code null} when the stats link no ammunition or it leaves a damage
   *     type unstated or states a negative one
   */
  @Nullable
  private static Double projectileDamage(@NotNull P4kItemStats stats) {
    return total(ammunitionDamage(stats));
  }

  private static boolean statesProjectileDamage(@NotNull P4kItemStats stats) {
    DamageByType damage = ammunitionDamage(stats);
    return damage != null && damage.statesAny();
  }

  @Nullable
  private static DamageByType ammunitionDamage(@NotNull P4kItemStats stats) {
    P4kItemStats.Weapon weapon = stats.weapon();
    return weapon == null || weapon.ammo() == null ? null : weapon.ammo().damage();
  }

  @Nullable
  private static Double total(@Nullable DamageByType damage) {
    return damage == null ? null : damage.total();
  }

  @NotNull
  private static Stream<FireAction> fireActions(@Nullable P4kItemStats.Weapon weapon) {
    return weapon == null || weapon.fireActions() == null
        ? Stream.empty()
        : weapon.fireActions().stream().filter(Objects::nonNull);
  }

  @Nullable
  private static Double physicalMultiplier(@NotNull P4kItemStats stats) {
    P4kItemStats.Armor armor = stats.armor();
    if (armor == null || armor.damageResistance() == null) {
      return null;
    }
    return field(armor.damageResistance().physical(), P4kItemStats.Resistance::multiplier);
  }

  @Nullable
  private static Double salvage(
      @NotNull P4kItemStats stats, @NotNull Function<P4kItemStats.Salvage, Double> field) {
    P4kItemStats.WeaponModifier modifier = stats.weaponModifier();
    return modifier == null ? null : field(modifier.salvage(), field);
  }

  @Nullable
  private static <B> Double field(@Nullable B block, @NotNull Function<B, Double> getter) {
    return block == null ? null : getter.apply(block);
  }
}
