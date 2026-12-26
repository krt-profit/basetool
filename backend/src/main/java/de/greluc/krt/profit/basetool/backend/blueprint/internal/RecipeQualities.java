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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityAdjustment;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityContribution;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEntry;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEvaluation;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityFormula;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityRecipes;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.TargetValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SequenceDps;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes the recipe view's values at a member's branch and qualities (REQ-INV-074): every stat
 * through {@link QualityFormula}, and per fire mode the damage and fire rate before the alpha and
 * the nominal damage per second are derived from them; that of a sequence by {@link SequenceDps}.
 */
final class RecipeQualities {

  /** The property key of the modifier that scales a fire mode's damage. */
  static final String WEAPON_DAMAGE_KEY = "weapon_damage";

  /** The property key of the modifier that scales a fire mode's fire rate. */
  static final String WEAPON_FIRE_RATE_KEY = "weapon_firerate";

  /** How far a value may lie from its base, relative to it, and still count as unchanged. */
  private static final double CHANGE_TOLERANCE = 1e-9;

  /**
   * The position a malformed slot path reads as; no recipe has it, so the formula rejects it as
   * {@code unknownSlot} in entry order.
   */
  private static final BlueprintRecipePosition MALFORMED_POSITION =
      new BlueprintRecipePosition(-1, BlueprintCostRoot.MANDATORY, null, List.of());

  private RecipeQualities() {}

  /**
   * Computes the values.
   *
   * @param recipe the stored recipe; its groups and modifiers are read
   * @param baseStats the crafted item's stored base values
   * @param modes every stored fire-mode entry of the crafted weapon
   * @param request the member's branch and qualities
   * @return the values, or the rejection of the qualities
   */
  @NotNull
  static RecipeQualityResponse of(
      @NotNull Blueprint recipe,
      @NotNull List<BlueprintStatBaseDto> baseStats,
      @NotNull List<GameItemWeaponMode> modes,
      @NotNull RecipeQualityRequest request) {
    Set<BlueprintRecipePosition> chosen =
        request.chosenGroups().stream()
            .map(BlueprintRecipePositionDto::toPosition)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    QualityRecipe qualityRecipe = QualityRecipes.of(recipe, chosen);
    List<ValueAssumption> fireRateAssumptions =
        QualityAssumptions.ofFireRate(recipe.getOutputItem());
    List<QualityEntry> entries = new ArrayList<>(request.qualities().size());
    for (RecipeQualityRequest.RecipeQualityEntry entry : request.qualities()) {
      BlueprintRecipePosition position = entry.position().toPosition();
      entries.add(
          new QualityEntry(position == null ? MALFORMED_POSITION : position, entry.quality()));
    }
    return switch (QualityFormula.evaluate(qualityRecipe, entries)) {
      case QualityEvaluation.Rejected rejected ->
          new RecipeQualityResponse(
              QualityFormula.FORMULA_VERSION, rejected.rejection(), List.of(), List.of());
      case QualityEvaluation.Evaluated evaluated ->
          new RecipeQualityResponse(
              QualityFormula.FORMULA_VERSION,
              null,
              stats(qualityRecipe, evaluated, baseStats, fireRateAssumptions),
              weaponModes(evaluated, modes, fireRateAssumptions));
    };
  }

  /**
   * Computes the fire modes at the qualities.
   *
   * @param evaluated the formula's result
   * @param modes every stored fire-mode entry of the weapon
   * @param fireRateAssumptions the assumptions behind a changed fire rate
   * @return one entry per stored one
   */
  @NotNull
  private static List<RecipeQualityResponse.RecipeQualityWeaponMode> weaponModes(
      @NotNull QualityEvaluation.Evaluated evaluated,
      @NotNull List<GameItemWeaponMode> modes,
      @NotNull List<ValueAssumption> fireRateAssumptions) {
    List<WeaponFireMode> weapon = modes.stream().map(WeaponFireMode::of).toList();
    return modes.stream()
        .map(mode ->
            weaponMode(
                evaluated,
                mode,
                SequenceDps.of(
                    weapon,
                    mode.getModeIndex(),
                    damage -> evaluated.valueOf(WEAPON_DAMAGE_KEY, damage).value()),
                fireRateAssumptions))
        .toList();
  }

  /**
   * Lists every stat the recipe's branch affects or an unchosen branch could affect, in recipe
   * order.
   *
   * @param recipe the evaluable recipe
   * @param evaluated the formula's result
   * @param baseStats the stored base values
   * @param fireRateAssumptions the assumptions behind a changed fire rate
   * @return one entry per stat
   */
  @NotNull
  private static List<RecipeQualityResponse.RecipeQualityStat> stats(
      @NotNull QualityRecipe recipe,
      @NotNull QualityEvaluation.Evaluated evaluated,
      @NotNull List<BlueprintStatBaseDto> baseStats,
      @NotNull List<ValueAssumption> fireRateAssumptions) {
    Map<String, Double> bases = new HashMap<>();
    baseStats.forEach(stat -> bases.put(stat.propertyKey(), stat.baseValue()));
    Set<String> targets = new LinkedHashSet<>();
    recipe.contributions().stream().map(QualityContribution::target).forEach(targets::add);
    targets.addAll(recipe.unresolvedTargets());
    List<RecipeQualityResponse.RecipeQualityStat> stats = new ArrayList<>(targets.size());
    for (String target : targets) {
      QualityAdjustment adjustment =
          Objects.requireNonNull(evaluated.adjustments().get(target), target);
      Double base = bases.get(target);
      Double change = change(adjustment);
      List<ValueAssumption> assumptions =
          WEAPON_FIRE_RATE_KEY.equals(target) ? fireRateAssumptions : List.of();
      if (base == null) {
        QualityState state = stateOf(adjustment);
        stats.add(
            new RecipeQualityResponse.RecipeQualityStat(
                target, state, change, null, null, whenChanged(adjustment, assumptions)));
      } else {
        TargetValue value = evaluated.valueOf(target, base);
        stats.add(
            new RecipeQualityResponse.RecipeQualityStat(
                target,
                value.state(),
                value.state() == QualityState.ADJUSTED ? change : null,
                base,
                value.value(),
                whenChanged(base, value.value(), assumptions)));
      }
    }
    return stats;
  }

  /**
   * Keeps the assumptions behind a change of a stat without a stored base value only where the
   * qualities make one.
   *
   * @param adjustment the combined change
   * @param assumptions the assumptions behind the change
   * @return the assumptions, empty for a factor of 1, a summand of 0 and no change at all
   */
  @NotNull
  private static List<ValueAssumption> whenChanged(
      @NotNull QualityAdjustment adjustment, @NotNull List<ValueAssumption> assumptions) {
    return switch (adjustment) {
      case QualityAdjustment.Factor factor -> whenChanged(1.0, factor.factor(), assumptions);
      case QualityAdjustment.Summand summand -> whenChanged(0.0, summand.sum(), assumptions);
      case QualityAdjustment.Unavailable _ -> List.of();
    };
  }

  /**
   * Keeps the assumptions behind a change only where the value differs from the one before it.
   *
   * @param before the value before the change, or {@code null}
   * @param after the value after the change, or {@code null}
   * @param assumptions the assumptions behind the change
   * @return the assumptions, empty when either value is missing or both are equal
   */
  @NotNull
  static List<ValueAssumption> whenChanged(
      @Nullable Double before, @Nullable Double after, @NotNull List<ValueAssumption> assumptions) {
    if (before == null || after == null) {
      return List.of();
    }
    double tolerance = CHANGE_TOLERANCE * Math.max(1.0, Math.abs(before));
    return Math.abs(after - before) <= tolerance ? List.of() : assumptions;
  }

  /**
   * Computes one fire mode's inputs and nominal values at the qualities.
   *
   * @param evaluated the formula's result
   * @param mode the stored fire mode
   * @param sequence the damage per second of the sequence the mode is, or {@code null}
   * @param fireRateAssumptions the assumptions behind a changed fire rate
   * @return the mode's values
   */
  @NotNull
  private static RecipeQualityResponse.RecipeQualityWeaponMode weaponMode(
      @NotNull QualityEvaluation.Evaluated evaluated,
      @NotNull GameItemWeaponMode mode,
      @Nullable NominalProjectile.Channels sequence,
      @NotNull List<ValueAssumption> fireRateAssumptions) {
    boolean projectile = mode.getDamagePerPellet() != null;
    TargetValue damage =
        evaluated.valueOf(
            WEAPON_DAMAGE_KEY, projectile ? mode.getDamagePerPellet() : mode.getDamagePerSecond());
    TargetValue fireRate = evaluated.valueOf(WEAPON_FIRE_RATE_KEY, mode.getFireRate());
    Double damagePerPellet = projectile ? damage.value() : null;
    NominalProjectile.Values projection =
        BlueprintWeaponModeDto.projection(
            mode.getModeKind(), mode.getPellets(), damagePerPellet, fireRate.value());
    Double nominalDps = BlueprintWeaponModeDto.nominalDps(projection, sequence);
    List<ValueAssumption> rateAssumptions =
        whenChanged(mode.getFireRate(), fireRate.value(), fireRateAssumptions);
    return new RecipeQualityResponse.RecipeQualityWeaponMode(
        mode.getModeIndex(),
        damage.state(),
        damagePerPellet,
        projectile ? null : damage.value(),
        fireRate.state(),
        fireRate.value(),
        projection == null ? null : NominalProjectile.total(projection.alpha()),
        nominalDps,
        rateAssumptions,
        dpsAssumptions(nominalDps, sequence, rateAssumptions));
  }

  /**
   * Names what a damage per second rests on.
   *
   * @param nominalDps the damage per second, or {@code null}
   * @param sequence that of the sequence, or {@code null} for one that follows from the fire rate
   * @param rateAssumptions the assumptions behind the fire rate
   * @return the assumptions, empty without a damage per second
   */
  @NotNull
  private static List<ValueAssumption> dpsAssumptions(
      @Nullable Double nominalDps,
      @Nullable NominalProjectile.Channels sequence,
      @NotNull List<ValueAssumption> rateAssumptions) {
    if (nominalDps == null) {
      return List.of();
    }
    return sequence == null ? rateAssumptions : List.of(ValueAssumption.SEQUENCE_TIMING);
  }

  /**
   * Returns an adjustment's own outcome, for a stat without a stored base value.
   *
   * @param adjustment the adjustment
   * @return {@code ADJUSTED} for a factor or summand, the reason otherwise
   */
  @NotNull
  private static QualityState stateOf(@NotNull QualityAdjustment adjustment) {
    return switch (adjustment) {
      case QualityAdjustment.Factor _, QualityAdjustment.Summand _ -> QualityState.ADJUSTED;
      case QualityAdjustment.Unavailable unavailable -> unavailable.state();
    };
  }

  /**
   * Returns an adjustment's combined change.
   *
   * @param adjustment the adjustment
   * @return the factor or summand, {@code null} when unavailable
   */
  @Nullable
  private static Double change(@NotNull QualityAdjustment adjustment) {
    return switch (adjustment) {
      case QualityAdjustment.Factor factor -> factor.factor();
      case QualityAdjustment.Summand summand -> summand.sum();
      case QualityAdjustment.Unavailable _ -> null;
    };
  }
}
