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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A damage in damage points, one amount per damage type; {@code null} for a type that is not
 * stated.
 *
 * @param physical the physical damage
 * @param energy the energy damage
 * @param distortion the distortion damage
 * @param thermal the thermal damage
 * @param biochemical the biochemical damage
 * @param stun the stun damage
 */
@Embeddable
public record DamageByType(
    @Column(name = "damage_physical") @Nullable Double physical,
    @Column(name = "damage_energy") @Nullable Double energy,
    @Column(name = "damage_distortion") @Nullable Double distortion,
    @Column(name = "damage_thermal") @Nullable Double thermal,
    @Column(name = "damage_biochemical") @Nullable Double biochemical,
    @Column(name = "damage_stun") @Nullable Double stun) {

  /**
   * Sums the damage types.
   *
   * @return the sum, or {@code null} when a type is unstated or negative, since the damage is not
   *     known then
   */
  @Nullable
  public Double total() {
    List<Double> amounts = amounts();
    return amounts.stream().allMatch(amount -> amount != null && amount >= 0)
        ? Double.valueOf(amounts.stream().mapToDouble(Double::doubleValue).sum())
        : null;
  }

  /**
   * Tells whether a damage type is stated at all.
   *
   * @return {@code true} when at least one is
   */
  public boolean statesAny() {
    return amounts().stream().anyMatch(Objects::nonNull);
  }

  /**
   * Completes a damage that names only the types it deals.
   *
   * @return the damage with zero for every type that is not stated
   */
  @NotNull
  public DamageByType withZeros() {
    return new DamageByType(
        orZero(physical),
        orZero(energy),
        orZero(distortion),
        orZero(thermal),
        orZero(biochemical),
        orZero(stun));
  }

  @NotNull
  private static Double orZero(@Nullable Double amount) {
    return amount == null ? Double.valueOf(0) : amount;
  }

  @NotNull
  private List<@Nullable Double> amounts() {
    return Arrays.asList(physical, energy, distortion, thermal, biochemical, stun);
  }

  /**
   * Lists the damage types.
   *
   * @return the damage by the name of its type, or {@code null} unless every type is stated, since
   *     the damage is not known without one of them
   */
  @Nullable
  @Unmodifiable
  public Map<String, Double> channels() {
    if (physical == null
        || energy == null
        || distortion == null
        || thermal == null
        || biochemical == null
        || stun == null) {
      return null;
    }
    return Map.of(
        "physical", physical,
        "energy", energy,
        "distortion", distortion,
        "thermal", thermal,
        "biochemical", biochemical,
        "stun", stun);
  }

  /**
   * Lists the damage types after a change of each amount.
   *
   * @param change the change; it gives {@code null} when the changed amount is unknown
   * @return the changed damage by the name of its type, or {@code null} unless every type is stated
   */
  @Nullable
  public Map<String, Double> channels(@NotNull Function<Double, Double> change) {
    Map<String, Double> stated = channels();
    if (stated == null) {
      return null;
    }
    Map<String, Double> changed = new HashMap<>();
    stated.forEach((type, amount) -> changed.put(type, change.apply(amount)));
    return changed;
  }

  /**
   * Multiplies every stated damage type.
   *
   * @param factor the factor
   * @return the damage times the factor; a type that is not stated stays so
   */
  @NotNull
  public DamageByType times(double factor) {
    return new DamageByType(
        times(physical, factor),
        times(energy, factor),
        times(distortion, factor),
        times(thermal, factor),
        times(biochemical, factor),
        times(stun, factor));
  }

  @Nullable
  private static Double times(@Nullable Double amount, double factor) {
    return amount == null ? null : Double.valueOf(amount * factor);
  }
}
