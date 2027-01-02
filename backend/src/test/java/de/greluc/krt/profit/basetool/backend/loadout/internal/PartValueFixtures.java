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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGrid;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightController;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutput;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignature;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDraw;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemFactValue;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Seeds the stored values of catalogue items as the P4K import writes them. */
@RequiredArgsConstructor
final class PartValueFixtures {

  private final EntityManager entityManager;

  /**
   * Stores a base value.
   *
   * @param item the item
   * @param property what the value is
   * @param value the value
   */
  void stat(@NotNull UUID item, @NotNull BlueprintStatProperty property, double value) {
    GameItemStat stat = new GameItemStat();
    stat.setGameItem(itemOf(item));
    stat.setProperty(property);
    stat.setBaseValue(value);
    stat.setSource(GameItemStatSource.P4K);
    store(stat);
  }

  /**
   * Stores a fact.
   *
   * @param item the item
   * @param fact what the value is
   * @param value the value
   */
  void fact(@NotNull UUID item, @NotNull GameItemFact fact, double value) {
    GameItemFactValue stored = new GameItemFactValue();
    stored.setGameItem(itemOf(item));
    stored.setFact(fact);
    stored.setFactValue(value);
    stored.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
    store(stored);
  }

  /**
   * Stores everything a flight with a quantum drive is computed from.
   *
   * @param item the drive
   * @param speed its top speed in metres per second
   */
  void quantumDrive(@NotNull UUID item, double speed) {
    stat(item, BlueprintStatProperty.QUANTUM_SPEED, speed);
    fact(item, GameItemFact.QUANTUM_ENGAGE_SPEED, speed / 10);
    fact(item, GameItemFact.QUANTUM_STAGE_ONE_ACCEL_RATE, 1_000_000);
    fact(item, GameItemFact.QUANTUM_STAGE_TWO_ACCEL_RATE, 2_000_000);
    fact(item, GameItemFact.QUANTUM_SPOOL_UP_TIME, 5);
    fact(item, GameItemFact.QUANTUM_COOLDOWN_TIME, 10);
  }

  /**
   * Stores a ship weapon with one rapid fire mode of one projectile.
   *
   * @param item the weapon
   * @param physical the physical damage of a projectile
   * @param energy its energy damage
   * @param fireRate the discharges per minute
   */
  void gun(@NotNull UUID item, double physical, double energy, double fireRate) {
    itemOf(item).setKind(GameItemKind.VEHICLE_WEAPON);
    store(mode(item, 0, 0, WeaponFireModeKind.RAPID, damage(physical, energy), fireRate, null));
  }

  /**
   * Builds an entry of a weapon's fire modes.
   *
   * @param item the weapon
   * @param position the entry's place in the weapon's list
   * @param index the fire mode it belongs to
   * @param kind the kind of the fire mode
   * @param damage the damage of one projectile, or {@code null}
   * @param fireRate the discharges per minute, or {@code null}
   * @param burst the timing of a burst, or {@code null}
   * @return the entry, not stored yet
   */
  @NotNull
  GameItemWeaponMode mode(
      @NotNull UUID item,
      int position,
      int index,
      @NotNull WeaponFireModeKind kind,
      @Nullable DamageByType damage,
      @Nullable Double fireRate,
      @Nullable WeaponBurst burst) {
    GameItemWeaponMode mode = mode(position, index, kind, damage, fireRate, burst);
    mode.setGameItem(itemOf(item));
    return mode;
  }

  /**
   * Builds an entry of the fire modes of no weapon in particular.
   *
   * @param position the entry's place in the weapon's list
   * @param index the fire mode it belongs to
   * @param kind the kind of the fire mode
   * @param damage the damage of one projectile, or {@code null}
   * @param fireRate the discharges per minute, or {@code null}
   * @param burst the timing of a burst, or {@code null}
   * @return the entry, which no database takes without a weapon
   */
  static @NotNull GameItemWeaponMode mode(
      int position,
      int index,
      @NotNull WeaponFireModeKind kind,
      @Nullable DamageByType damage,
      @Nullable Double fireRate,
      @Nullable WeaponBurst burst) {
    Double total = damage == null ? null : damage.total();
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setPosition(position);
    mode.setModeIndex(index);
    mode.setModeKind(kind);
    mode.setPellets(damage == null ? null : 1);
    mode.setDamagePerPellet(total == null || total == 0 ? null : total);
    mode.setFireRate(fireRate);
    mode.setDetails(new WeaponModeDetails(damage, burst, null, null, null, null, null));
    mode.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
    return mode;
  }

  /**
   * Builds an entry that holds steps of a fire sequence.
   *
   * @param position the entry's place in the weapon's list
   * @param damage the damage of one projectile, or {@code null}
   * @param fireRate the discharges per minute of the action the steps fire
   * @param sequence the steps, or {@code null} when their timing is not stored
   * @return the entry of the first fire mode, of no weapon in particular
   */
  static @NotNull GameItemWeaponMode sequence(
      int position,
      @Nullable DamageByType damage,
      @Nullable Double fireRate,
      @Nullable WeaponSequence sequence) {
    GameItemWeaponMode mode =
        mode(position, 0, WeaponFireModeKind.SEQUENCE, damage, fireRate, null);
    mode.setDetails(mode.getDetails().withSequence(sequence));
    return mode;
  }

  /**
   * States a physical and an energy damage.
   *
   * @param physical the physical damage
   * @param energy the energy damage
   * @return the damage, nothing of any other type
   */
  static @NotNull DamageByType damage(double physical, double energy) {
    return new DamageByType(physical, energy, 0.0, 0.0, 0.0, 0.0);
  }

  /**
   * Stores what a missile deals.
   *
   * @param item the missile
   * @param damage its damage
   */
  void missile(@NotNull UUID item, @NotNull DamageByType damage) {
    store(
        new GameItemMissile(
            item, new MissileValues(damage, null, null), P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores what a cargo grid holds.
   *
   * @param item the grid
   * @param scu its capacity
   * @param miningOnly whether it takes mined goods only, or {@code null} when not stated
   */
  void grid(@NotNull UUID item, double scu, @Nullable Boolean miningOnly) {
    grid(item, scu, miningOnly, List.of());
  }

  /**
   * Stores what a cargo grid holds and takes.
   *
   * @param item the grid
   * @param scu its capacity
   * @param miningOnly whether it takes mined goods only, or {@code null} when not stated
   * @param containerScu the container sizes it takes, or {@code null} when not known
   */
  void grid(
      @NotNull UUID item,
      double scu,
      @Nullable Boolean miningOnly,
      @Nullable List<Double> containerScu) {
    store(
        new GameItemCargoGrid(
            item, new CargoGridValues(scu, miningOnly, containerScu), P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores the power a component generates.
   *
   * @param item the component
   * @param power the amount
   * @param unit its unit
   */
  void power(@NotNull UUID item, double power, @NotNull ResourceFlowUnit unit) {
    store(
        new GameItemResourceOutput(
            item, new ResourceOutputValues(power, unit, null, null), P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores the coolant a component generates in SRU per second.
   *
   * @param item the component
   * @param coolant the amount
   */
  void coolant(@NotNull UUID item, double coolant) {
    store(
        new GameItemResourceOutput(
            item,
            new ResourceOutputValues(null, null, coolant, ResourceFlowUnit.SRU_PER_SECOND),
            P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores the online signature of a component.
   *
   * @param item the component
   * @param em its electromagnetic signature
   * @param ir its infrared signature
   */
  void signature(@NotNull UUID item, double em, double ir) {
    store(
        new GameItemSignature(
            item, new SignatureValues(em, ir, null, null), P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores the limits of a flight controller.
   *
   * @param item the flight controller
   * @param limits the limits
   */
  void flight(@NotNull UUID item, @NotNull FlightValues limits) {
    store(new GameItemFlightController(item, limits, P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores that a component draws a resource without a stated amount.
   *
   * @param item the component
   * @param power whether it draws power
   * @param coolant whether it draws coolant
   */
  void unstatedDraw(@NotNull UUID item, boolean power, boolean coolant) {
    store(
        new GameItemUnstatedDraw(
            item, new UnstatedDrawValues(power, coolant), P4kValueOrigin.UNENCRYPTED));
  }

  /**
   * Stores a row.
   *
   * @param row the row
   */
  void store(@NotNull Object row) {
    entityManager.persist(row);
    entityManager.flush();
  }

  private @NotNull GameItem itemOf(@NotNull UUID item) {
    return entityManager.find(GameItem.class, item);
  }
}
