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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values of a recipe's crafted item at the chosen branch and qualities, computed with the p4kx
 * formula (REQ-INV-074).
 *
 * @param formulaVersion the formula version the values follow
 * @param rejection why the qualities were rejected, {@code null} when they were evaluated
 * @param stats one entry per stat a modifier of the chosen branch affects or an unchosen branch
 *     could affect, empty on a rejection
 * @param weaponModes one entry per fire-mode entry of the crafted weapon in the order of the
 *     recipe's {@code weaponModes}, empty on a rejection
 */
public record RecipeQualityResponse(
    int formulaVersion,
    @Nullable QualityRejection rejection,
    @NotNull @Unmodifiable List<RecipeQualityStat> stats,
    @NotNull @Unmodifiable List<RecipeQualityWeaponMode> weaponModes) {

  /**
   * Copies the lists.
   *
   * @param formulaVersion the version
   * @param rejection the rejection
   * @param stats the stats
   * @param weaponModes the fire modes
   */
  public RecipeQualityResponse {
    stats = List.copyOf(stats);
    weaponModes = List.copyOf(weaponModes);
  }

  /**
   * One stat's combined change and value.
   *
   * @param propertyKey the stat's property key
   * @param state the outcome of the change
   * @param change the combined factor of a multiplier or summand of an additive stat, {@code null}
   *     unless the state is {@code ADJUSTED}
   * @param base the crafted item's base value, {@code null} when not stored
   * @param value the value at the qualities, {@code null} without a base value or a change
   * @param assumptions the assumptions the change and the value rest on, empty when they are
   *     evidenced
   */
  public record RecipeQualityStat(
      @NotNull String propertyKey,
      @NotNull QualityState state,
      @Nullable Double change,
      @Nullable Double base,
      @Nullable Double value,
      @NotNull @Unmodifiable List<ValueAssumption> assumptions) {}

  /**
   * One fire mode's inputs and nominal values at the qualities.
   *
   * @param modeIndex the fire mode's slot, matching {@code BlueprintWeaponModeDto.modeIndex}
   * @param damageState the outcome of the damage change
   * @param damagePerPellet the damage of one projectile at the qualities, or {@code null}
   * @param damagePerSecond a beam's damage per second at the qualities, or {@code null}
   * @param fireRateState the outcome of the fire-rate change
   * @param fireRate the discharges per minute at the qualities, or {@code null}
   * @param alpha the damage of one discharge at the qualities, or {@code null}
   * @param nominalDps the theoretical damage per second at the qualities, or {@code null}; for a
   *     sequence that of all its steps, which the damage changes and the fire rate does not
   * @param fireRateAssumptions the assumptions the fire rate rests on, empty when it is evidenced;
   *     the damage and the alpha rest on none
   * @param nominalDpsAssumptions the assumptions the nominal damage per second rests on, empty when
   *     it is evidenced or not given
   */
  public record RecipeQualityWeaponMode(
      int modeIndex,
      @NotNull QualityState damageState,
      @Nullable Double damagePerPellet,
      @Nullable Double damagePerSecond,
      @NotNull QualityState fireRateState,
      @Nullable Double fireRate,
      @Nullable Double alpha,
      @Nullable Double nominalDps,
      @NotNull @Unmodifiable List<ValueAssumption> fireRateAssumptions,
      @NotNull @Unmodifiable List<ValueAssumption> nominalDpsAssumptions) {}
}
