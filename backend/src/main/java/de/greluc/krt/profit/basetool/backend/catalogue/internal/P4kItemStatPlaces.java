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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Names where a {@link P4kItemDto} holds what the item's stats are read from, as the places a
 * correction reaches.
 */
final class P4kItemStatPlaces {

  /** A weapon's base values per fire mode and ammunition. */
  static final String FIRE_MODES = "stats.weapon.fireModes";

  /** The damage of one projectile per damage type. */
  static final String PROJECTILE_DAMAGE = "stats.weapon.ammo.damage";

  /** The damage per second of a fire action per damage type. */
  static final String ACTION_DAMAGE = "stats.weapon.fireActions.damagePerSecond";

  /** Non-instantiable holder of static helpers. */
  private P4kItemStatPlaces() {}

  /**
   * Names the values a property is read from.
   *
   * @param property the blueprint stat
   * @return their places
   */
  @NotNull
  @Unmodifiable
  static Set<String> of(@NotNull BlueprintStatProperty property) {
    return switch (property) {
      case HEALTH_MAX_HEALTH -> Set.of("stats.health");
      case WEAPON_DAMAGE ->
          Set.of(PROJECTILE_DAMAGE, ACTION_DAMAGE, "stats.weapon.fireActions.hitType");
      case WEAPON_FIRE_RATE -> Set.of("stats.weapon.fireActions.fireRate");
      case SHIELD_MAX_HEALTH -> Set.of("stats.shield.maxHealth");
      case POWER_GENERATION -> Set.of("stats.powerPlant.powerOutput");
      case COOLANT_GENERATION -> Set.of("stats.cooler.coolingRate");
      case QUANTUM_SPEED -> Set.of("stats.quantumDrive.driveSpeed");
      case QUANTUM_FUEL_REQUIREMENT -> Set.of("stats.quantumDrive.fuelRequirement");
      case RADAR_MIN_AIM_ASSIST_DISTANCE -> Set.of("stats.radar.aimAssistDistanceMin");
      case RADAR_MAX_AIM_ASSIST_DISTANCE -> Set.of("stats.radar.aimAssistDistanceMax");
      case TRACTOR_FORCE -> Set.of("stats.tractorBeam.maxForce");
      case TRACTOR_MAX_DISTANCE -> Set.of("stats.tractorBeam.maxDistance");
      case TRACTOR_FULL_STRENGTH_DISTANCE -> Set.of("stats.tractorBeam.fullStrengthDistance");
      case TRACTOR_MAX_VOLUME -> Set.of("stats.tractorBeam.maxVolume");
      case HULL_SCRAPING_RADIUS -> Set.of("stats.weaponModifier.salvage.radiusMultiplier");
      case HULL_SCRAPING_SPEED -> Set.of("stats.weaponModifier.salvage.salvageSpeedMultiplier");
      case HULL_SCRAPING_EFFICIENCY -> Set.of("stats.weaponModifier.salvage.extractionEfficiency");
      case ARMOR_DAMAGE_MITIGATION -> Set.of("stats.armor.damageResistance.physical.multiplier");
      case ARMOR_TEMPERATURE_MIN -> Set.of("stats.clothing.temperatureResistanceMin");
      case ARMOR_TEMPERATURE_MAX -> Set.of("stats.clothing.temperatureResistanceMax");
      case ARMOR_RADIATION_CAPACITY -> Set.of("stats.clothing.radiationCapacity");
      case ARMOR_RADIATION_DISSIPATION -> Set.of("stats.clothing.radiationDissipationRate");
    };
  }
}
