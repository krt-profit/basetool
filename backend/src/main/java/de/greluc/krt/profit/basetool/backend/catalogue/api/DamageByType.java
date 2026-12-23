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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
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
   * Sums the stated damage types.
   *
   * @return the sum, or {@code null} when no type is stated
   */
  @Nullable
  public Double sum() {
    List<Double> amounts =
        Stream.of(physical, energy, distortion, thermal, biochemical, stun)
            .filter(Objects::nonNull)
            .toList();
    return amounts.isEmpty() ? null : amounts.stream().mapToDouble(Double::doubleValue).sum();
  }

  /**
   * Lists the stated damage types.
   *
   * @return the damage by the name of its type, without a type that is not stated
   */
  @NotNull
  @Unmodifiable
  public Map<String, Double> channels() {
    Map<String, Double> stated = new HashMap<>();
    state(stated, "physical", physical);
    state(stated, "energy", energy);
    state(stated, "distortion", distortion);
    state(stated, "thermal", thermal);
    state(stated, "biochemical", biochemical);
    state(stated, "stun", stun);
    return Map.copyOf(stated);
  }

  private static void state(
      @NotNull Map<String, Double> stated, @NotNull String type, @Nullable Double amount) {
    if (amount != null) {
      stated.put(type, amount);
    }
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
