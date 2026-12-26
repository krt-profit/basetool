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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A fire-mode entry's alpha and theoretical damage per second are derived as the p4kx weapon
 * projection derives them (REQ-P4K-030, ADR-0449).
 */
class BlueprintWeaponModeDtoTest {

  private static GameItemWeaponMode mode(
      WeaponFireModeKind kind, Integer pellets, Double damagePerPellet, Double fireRate) {
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setModeKind(kind);
    mode.setPellets(pellets);
    mode.setDamagePerPellet(damagePerPellet);
    mode.setFireRate(fireRate);
    mode.setFlightDistance(600.0);
    return mode;
  }

  @Test
  void aShotgunModeWithEightProjectiles_hasEightTimesTheDamageAsAlpha_andAlphaTimesRpmOver60() {
    BlueprintWeaponModeDto dto = dto(mode(WeaponFireModeKind.CONDITIONAL, 8, 5.75, 385.0));

    assertThat(dto.alpha()).isEqualTo(46.0);
    assertThat(dto.nominalDps()).isEqualTo(46.0 * 385.0 / 60);
    assertThat(dto.flightDistance()).isEqualTo(600.0);
  }

  @ParameterizedTest
  @EnumSource(
      value = WeaponFireModeKind.class,
      names = {"BURST", "CHARGED"})
  void aBurstOrChargedMode_hasNoAlphaAndNoDamagePerSecond(WeaponFireModeKind kind) {
    BlueprintWeaponModeDto dto = dto(mode(kind, 1, 30.0, 120.0));

    assertThat(dto.alpha()).isNull();
    assertThat(dto.nominalDps()).isNull();
  }

  @Test
  void anUnstatedInput_leavesTheDerivedValuesEmpty() {
    assertThat(dto(mode(WeaponFireModeKind.RAPID, null, 13.0, 800.0)).alpha()).isNull();
    BlueprintWeaponModeDto withoutRate = dto(mode(WeaponFireModeKind.SINGLE, 1, 13.0, null));
    assertThat(withoutRate.alpha()).isEqualTo(13.0);
    assertThat(withoutRate.nominalDps()).isNull();
  }

  @Test
  void aSequence_hasTheDpsOfAllItsSteps_onEachOfItsEntries_asAnEstimate() {
    List<BlueprintWeaponModeDto> dtos =
        BlueprintWeaponModeDto.of(
            List.of(sequence(5.0, 0), sequence(7.0, 1), mode(WeaponFireModeKind.RAPID)));

    assertThat(dtos)
        .extracting(BlueprintWeaponModeDto::alpha, BlueprintWeaponModeDto::nominalDps)
        .containsExactly(tuple(5.0, 12.0), tuple(7.0, 12.0), tuple(13.0, 26.0));
    assertThat(dtos)
        .extracting(BlueprintWeaponModeDto::nominalDpsAssumptions)
        .containsExactly(
            List.of(ValueAssumption.SEQUENCE_TIMING),
            List.of(ValueAssumption.SEQUENCE_TIMING),
            List.of());
  }

  @Test
  void aSequenceWhoseTimingIsNotStored_hasNoDps_insteadOfThatOfItsFireRate() {
    BlueprintWeaponModeDto dto = dto(mode(WeaponFireModeKind.SEQUENCE, 1, 13.0, 120.0));

    assertThat(dto.alpha()).isEqualTo(13.0);
    assertThat(dto.fireRate()).isEqualTo(120.0);
    assertThat(dto.nominalDps()).isNull();
    assertThat(dto.nominalDpsAssumptions()).isEmpty();
  }

  private static @NotNull BlueprintWeaponModeDto dto(@NotNull GameItemWeaponMode mode) {
    return BlueprintWeaponModeDto.of(List.of(mode)).getFirst();
  }

  /** The rapid second fire mode of a weapon whose first one is a sequence. */
  private static @NotNull GameItemWeaponMode mode(@NotNull WeaponFireModeKind kind) {
    GameItemWeaponMode mode = mode(kind, 1, 13.0, 120.0);
    mode.setModeIndex(1);
    return mode;
  }

  /**
   * Builds an entry of a sequence of two steps that each take half a second.
   *
   * @param damage the damage of the step's one projectile
   * @param position the step the entry holds
   * @return the entry
   */
  private static @NotNull GameItemWeaponMode sequence(double damage, int position) {
    GameItemWeaponMode mode = mode(WeaponFireModeKind.SEQUENCE, 1, damage, 900.0);
    mode.setDetails(
        new WeaponModeDetails(
            new DamageByType(damage, 0.0, 0.0, 0.0, 0.0, 0.0),
            null,
            null,
            null,
            null,
            null,
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                2,
                List.of(new WeaponSequenceStep(position, 0.5, WeaponDelayUnit.SECONDS, 1, true)))));
    return mode;
  }
}
