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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The stats of a catalogue item, the fields the contract's table "From a gameplay property to a
 * stat field" names. Each value is the stored field in the stored unit, {@code null} when the
 * Archive does not state it.
 *
 * @param health {@code SHealthComponentParams.Health}
 * @param weapon the weapon block
 * @param shield the shield block
 * @param quantumDrive the quantum drive block
 * @param powerPlant the power plant block
 * @param cooler the cooler block
 * @param armor the suit armour block
 * @param clothing the clothing block
 * @param radar the radar block
 * @param tractorBeam the tractor beam block
 * @param weaponModifier the attachable weapon modifier block
 * @param gaps the stat sources the item has whose values the catalogue does not carry; {@code null}
 *     or empty for none
 * @param origins the origin of each dataset the stats are read from: the strictest marker of the
 *     item's rows in it, of the linked row for {@link P4kStatSource#AMMUNITION} and {@link
 *     P4kStatSource#DAMAGE_RESISTANCE} (REQ-P4K-085); {@code null} or a missing source reads {@link
 *     P4kValueOrigin#ENCRYPTED}
 * @param unreadable the dataset and path of each cell of the item's rows the catalogue cannot read,
 *     by stat source, none for a source one of whose rows lacks a field; the import keeps every
 *     stored value one of these sources feeds (REQ-P4K-003)
 */
public record P4kItemStats(
    @Nullable Double health,
    @With @Valid @Nullable Weapon weapon,
    @Nullable Shield shield,
    @Nullable QuantumDrive quantumDrive,
    @Nullable PowerPlant powerPlant,
    @Nullable Cooler cooler,
    @Nullable Armor armor,
    @Nullable Clothing clothing,
    @Nullable Radar radar,
    @Nullable TractorBeam tractorBeam,
    @Nullable WeaponModifier weaponModifier,
    @Nullable Set<P4kStatGap> gaps,
    @Nullable Map<P4kStatSource, P4kValueOrigin> origins,
    @NotNull @Unmodifiable Map<P4kStatSource, Set<String>> unreadable) {

  /**
   * Whether one of some datasets does not tell every value.
   *
   * @param sources the datasets
   * @return {@code true} when a cell of one of them cannot be read or a row of it lacks a field
   */
  public boolean isUnreadable(@NotNull Set<P4kStatSource> sources) {
    return !Collections.disjoint(unreadable.keySet(), sources);
  }

  /**
   * Whether the catalogue lacks the values of one of the item's stat sources.
   *
   * @param gap the stat source
   * @return {@code true} when the stats list it among their gaps
   */
  public boolean lacks(@NotNull P4kStatGap gap) {
    return gaps != null && gaps.contains(gap);
  }

  /**
   * Returns the origin of a value read from the given datasets: the strictest of theirs.
   *
   * @param source a dataset the value is read from
   * @param more the further datasets it is read from
   * @return {@link P4kValueOrigin#ENCRYPTED} when one of them has no recorded origin, else the
   *     strictest of their origins
   */
  @NotNull
  public P4kValueOrigin originOf(@NotNull P4kStatSource source, @NotNull P4kStatSource... more) {
    return originOf(EnumSet.of(source, more));
  }

  /**
   * Returns the origin of a value read from the given datasets: the strictest of theirs.
   *
   * @param sources the datasets the value is read from
   * @return {@link P4kValueOrigin#ENCRYPTED} when one of them has no recorded origin, else the
   *     strictest of their origins
   */
  @NotNull
  public P4kValueOrigin originOf(@NotNull Set<P4kStatSource> sources) {
    return sources.stream()
        .map(this::recorded)
        .reduce(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin::and);
  }

  /**
   * Returns the strictest origin of every dataset the stats are read from.
   *
   * @return {@link P4kValueOrigin#ENCRYPTED} when no origin is recorded or one is encrypted
   */
  @NotNull
  public P4kValueOrigin origin() {
    return origins == null || origins.isEmpty()
        ? P4kValueOrigin.ENCRYPTED
        : origins.values().stream().reduce(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin::and);
  }

  @NotNull
  private P4kValueOrigin recorded(@NotNull P4kStatSource source) {
    P4kValueOrigin origin = origins == null ? null : origins.get(source);
    return origin == null ? P4kValueOrigin.ENCRYPTED : origin;
  }

  /**
   * The weapon block.
   *
   * @param fireActions the fire actions of the fire modes in stored order, a composite mode's
   *     children in its place
   * @param ammo the ammunition the magazine links to
   * @param fireModes the base values per fire mode and ammunition in list order (ADR-0449), or
   *     {@code null} when the catalogue holds no fire mode
   */
  public record Weapon(
      @With @Nullable List<FireAction> fireActions,
      @With @Nullable Ammo ammo,
      @Nullable List<@Valid FireMode> fireModes) {}

  /**
   * The base values of one fire mode and ammunition.
   *
   * @param modeIndex the fire mode's slot in the weapon's fire actions, counted from zero
   * @param kind the kind of the fire mode
   * @param ammunitionRole the role of the ammunition, or {@code null} when none is named
   * @param pellets the projectiles one discharge fires, or {@code null} when unstated
   * @param damagePerPellet the damage of one projectile summed over its damage types, or {@code
   *     null} when unstated
   * @param fireRate the discharges per minute, or {@code null} when unstated
   * @param beam the values of the beam the mode fires, or {@code null} for a mode that fires no
   *     beam or one that states no value
   * @param tool the values of the tool beam the mode fires, or {@code null} for a mode that fires
   *     none or one that states no value
   * @param flightDistance the metres a projectile flies before it expires, its speed times its
   *     lifetime, or {@code null} when unstated
   * @param details what the mode states besides, or {@code null} for nothing
   */
  public record FireMode(
      @PositiveOrZero int modeIndex,
      @jakarta.validation.constraints.NotNull @NotNull WeaponFireModeKind kind,
      @Nullable WeaponAmmunitionRole ammunitionRole,
      @Positive @Nullable Integer pellets,
      @Positive @Nullable Double damagePerPellet,
      @Positive @Nullable Double fireRate,
      @Valid @Nullable Beam beam,
      @Valid @Nullable Tool tool,
      @Positive @Nullable Double flightDistance,
      @Nullable WeaponModeDetails details) {}

  /**
   * The values of one tool beam: a salvage or repair beam's two repair rates and its material
   * efficiency, a healing beam's dose rate or a gathering beam's collection rate. A value the beam
   * does not state, or states as zero or less, is {@code null}.
   *
   * @param healthRepairRate the highest rate at which a salvage or repair beam restores health
   * @param damageMapRepairRate the highest rate at which a salvage or repair beam clears the damage
   *     map
   * @param materialEfficiency a salvage or repair beam's {@code materialEfficiency}
   * @param healingDoseRate a healing beam's {@code mSCUPerSec}, in thousandths of an SCU per second
   * @param collectionRate a gathering beam's {@code collectionRate}
   */
  public record Tool(
      @Positive @Nullable Double healthRepairRate,
      @Positive @Nullable Double damageMapRepairRate,
      @Positive @Nullable Double materialEfficiency,
      @Positive @Nullable Double healingDoseRate,
      @Positive @Nullable Double collectionRate) {}

  /**
   * The values of one beam.
   *
   * @param damagePerSecond the damage per second summed over its damage types, or {@code null} when
   *     unstated
   * @param fullDamageRange the distance in metres up to which the beam deals its full damage, or
   *     {@code null} when unstated
   * @param zeroDamageRange the distance in metres from which the beam deals no damage, never below
   *     {@code fullDamageRange}, or {@code null} when unstated
   */
  public record Beam(
      @Positive @Nullable Double damagePerSecond,
      @Positive @Nullable Double fullDamageRange,
      @Positive @Nullable Double zeroDamageRange) {

    /**
     * Whether the beam loses its damage no nearer than it starts to fade.
     *
     * @return {@code false} when both ranges are stated and {@code zeroDamageRange} is the shorter
     */
    @AssertTrue(message = "zeroDamageRange must not be below fullDamageRange")
    @JsonIgnore
    public boolean isRangeOrdered() {
      return fullDamageRange == null
          || zeroDamageRange == null
          || zeroDamageRange >= fullDamageRange;
    }
  }

  /**
   * One fire mode.
   *
   * @param fireRate rounds per minute
   * @param hitType {@code ElectricArc} for the mining beam of a mining laser, another value or
   *     {@code null}
   * @param damagePerSecond the beam's damage per second, the power of a mining laser
   */
  public record FireAction(
      @Nullable Double fireRate,
      @Nullable String hitType,
      @With @Nullable DamageByType damagePerSecond) {}

  /**
   * The ammunition of a weapon.
   *
   * @param damage the damage of one projectile
   */
  public record Ammo(@Nullable DamageByType damage) {}

  /**
   * The shield block.
   *
   * @param maxHealth {@code MaxShieldHealth}
   */
  public record Shield(@Nullable Double maxHealth) {}

  /**
   * The quantum drive block.
   *
   * @param driveSpeed {@code params.driveSpeed}, metres per second
   * @param fuelRequirement {@code quantumFuelRequirement}
   */
  public record QuantumDrive(@Nullable Double driveSpeed, @Nullable Double fuelRequirement) {}

  /**
   * The power plant block.
   *
   * @param powerOutput the amount of the first {@code Power} generation flow
   */
  public record PowerPlant(@Nullable Double powerOutput) {}

  /**
   * The cooler block.
   *
   * @param coolingRate the amount of the first {@code Coolant} generation flow
   */
  public record Cooler(@Nullable Double coolingRate) {}

  /**
   * The suit armour block.
   *
   * @param damageResistance the linked {@code DamageResistanceMacro}, or {@code null}
   */
  public record Armor(@Nullable DamageResistance damageResistance) {}

  /**
   * The damage resistance of an armour, bound to the physical type the SC Wiki compares with.
   *
   * @param physical {@code PhysicalResistance}
   */
  public record DamageResistance(@Nullable Resistance physical) {}

  /**
   * One damage type's resistance.
   *
   * @param multiplier the share of the damage that passes
   */
  public record Resistance(@Nullable Double multiplier) {}

  /**
   * The clothing block.
   *
   * @param temperatureResistanceMin the lowest tolerated temperature, degrees Celsius
   * @param temperatureResistanceMax the highest tolerated temperature, degrees Celsius
   * @param radiationCapacity {@code RadiationResistance.MaximumRadiationCapacity}
   * @param radiationDissipationRate {@code RadiationResistance.RadiationDissipationRate}
   */
  public record Clothing(
      @Nullable Double temperatureResistanceMin,
      @Nullable Double temperatureResistanceMax,
      @Nullable Double radiationCapacity,
      @Nullable Double radiationDissipationRate) {}

  /**
   * The radar block.
   *
   * @param aimAssistDistanceMin {@code aimAssist.distanceMinAssignment}, metres
   * @param aimAssistDistanceMax {@code aimAssist.distanceMaxAssignment}, metres
   */
  public record Radar(
      @Nullable Double aimAssistDistanceMin, @Nullable Double aimAssistDistanceMax) {}

  /**
   * The tractor beam block.
   *
   * @param maxForce the maximum force
   * @param maxDistance the maximum distance, metres
   * @param fullStrengthDistance the full-strength distance, metres
   * @param maxVolume the maximum volume
   */
  public record TractorBeam(
      @Nullable Double maxForce,
      @Nullable Double maxDistance,
      @Nullable Double fullStrengthDistance,
      @Nullable Double maxVolume) {}

  /**
   * The attachable weapon modifier block.
   *
   * @param salvage the first {@code SSalvageModifier}, or {@code null}
   */
  public record WeaponModifier(@Nullable Salvage salvage) {}

  /**
   * A salvage modifier.
   *
   * @param radiusMultiplier the scraper radius multiplier
   * @param salvageSpeedMultiplier the scraper speed multiplier
   * @param extractionEfficiency the extraction efficiency, a fraction of one
   */
  public record Salvage(
      @Nullable Double radiusMultiplier,
      @Nullable Double salvageSpeedMultiplier,
      @Nullable Double extractionEfficiency) {}
}
