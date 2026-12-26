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

package de.greluc.krt.profit.basetool.frontend.blueprint.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code RecipeQualityResponse}: a recipe's values at the chosen
 * branch and qualities, computed by the backend with the p4kx formula.
 *
 * @param formulaVersion the formula version the values follow
 * @param rejection {@code "INVALID_QUALITY"}, {@code "DUPLICATE_SLOT"} or {@code "UNKNOWN_SLOT"},
 *     {@code null} when the qualities were evaluated
 * @param stats one entry per stat the recipe can change
 * @param weaponModes one entry per fire mode of the crafted weapon
 */
@DtoMirror
public record RecipeQualityResponse(
    int formulaVersion,
    @Nullable @BackendEnumAsString String rejection,
    List<RecipeQualityStat> stats,
    List<RecipeQualityWeaponMode> weaponModes) {

  /**
   * One stat's combined change and value.
   *
   * @param propertyKey the stat's property key
   * @param state the outcome, e.g. {@code "ADJUSTED"} or {@code "SELECTION_REQUIRED"}
   * @param change the combined factor or summand, {@code null} unless adjusted
   * @param base the crafted item's base value, or {@code null}
   * @param value the value at the qualities, or {@code null}
   * @param assumptions the assumptions the change and the value rest on, e.g. {@code
   *     "SHIP_WEAPON_FIRE_RATE"}; empty when they are evidenced
   */
  public record RecipeQualityStat(
      String propertyKey,
      @BackendEnumAsString String state,
      @Nullable Double change,
      @Nullable Double base,
      @Nullable Double value,
      List<String> assumptions) {}

  /**
   * One fire mode's inputs and nominal values at the qualities.
   *
   * @param modeIndex the fire mode's slot
   * @param damageState the outcome of the damage change
   * @param damagePerPellet the damage of one projectile, or {@code null}
   * @param damagePerSecond a beam's damage per second, or {@code null}
   * @param fireRateState the outcome of the fire-rate change
   * @param fireRate the discharges per minute, or {@code null}
   * @param alpha the damage of one discharge, or {@code null}
   * @param nominalDps the theoretical damage per second, that of all steps for a sequence, or
   *     {@code null}
   * @param fireRateAssumptions the assumptions the fire rate rests on, empty when it is evidenced
   * @param nominalDpsAssumptions the assumptions the nominal damage per second rests on, empty when
   *     it is evidenced or not given
   */
  public record RecipeQualityWeaponMode(
      int modeIndex,
      @BackendEnumAsString String damageState,
      @Nullable Double damagePerPellet,
      @Nullable Double damagePerSecond,
      @BackendEnumAsString String fireRateState,
      @Nullable Double fireRate,
      @Nullable Double alpha,
      @Nullable Double nominalDps,
      List<String> fireRateAssumptions,
      List<String> nominalDpsAssumptions) {}
}
