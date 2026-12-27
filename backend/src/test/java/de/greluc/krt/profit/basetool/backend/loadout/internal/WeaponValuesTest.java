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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** The damage per second of a gun that fires a sequence (REQ-LCALC-003, REQ-LCALC-004). */
class WeaponValuesTest {

  @Test
  void stepsOfDifferentDamage_haveOneDps_andNoAlpha() {
    LoadoutWeaponDto gun = gun(entry(0, 5.0, sequence(2, 0)), entry(1, 7.0, sequence(2, 1)));

    assertThat(gun.nominalDps().total()).isEqualTo(6.0);
    assertThat(gun.nominalDpsAssumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
    assertThat(gun.alpha()).isNull();
    assertThat(gun.fireRate()).isNull();
  }

  @Test
  void stepsThatDifferInTheirRateAlone_keepTheirAlpha_besideTheDps() {
    GameItemWeaponMode slower = entry(1, 5.0, sequence(2, 1));
    slower.setFireRate(30.0);

    LoadoutWeaponDto gun = gun(entry(0, 5.0, sequence(2, 0)), slower);

    assertThat(gun.alpha().total()).isEqualTo(5.0);
    assertThat(gun.nominalDps().total()).isEqualTo(5.0);
    assertThat(gun.fireRate()).isNull();
  }

  @Test
  void aStepTwoAmmunitionsCanFire_andAStepNoEntryHolds_leaveNoDps() {
    assertThat(gun(entry(0, 5.0, sequence(1, 0)), entry(1, 7.0, sequence(1, 0))).nominalDps())
        .isNull();
    LoadoutWeaponDto incomplete = gun(entry(0, 5.0, sequence(2, 0)));
    assertThat(incomplete.nominalDps()).isNull();
    assertThat(incomplete.nominalDpsAssumptions()).isEmpty();
    assertThat(incomplete.alpha().total()).isEqualTo(5.0);
  }

  @Test
  void anEntryWithoutSteps_andOneOfAnotherSequence_leaveNoDps() {
    assertThat(gun(entry(0, 5.0, sequence(1, 0)), entry(1, 7.0, null)).nominalDps()).isNull();
    assertThat(gun(entry(0, 5.0, sequence(2, 0)), entry(1, 7.0, sequence(3, 1))).nominalDps())
        .isNull();
  }

  @Test
  void aStepThatFiresABurst_leavesNoDps() {
    WeaponSequenceStep burst = sequence(2, 1).steps().getFirst().withSingleShot(false);

    LoadoutWeaponDto gun =
        gun(
            entry(0, 5.0, sequence(2, 0)),
            entry(1, 5.0, new WeaponSequence(WeaponSequenceMode.LOOPING, 2, List.of(burst))));

    assertThat(gun.nominalDps()).isNull();
  }

  @Test
  void aCraftedRate_changesNoSequenceDps_butACraftedDamageDoes() {
    QualityEffect twice =
        (property, base) ->
            new CraftedValue(
                base == null ? null : base * 2,
                property == BlueprintStatProperty.WEAPON_FIRE_RATE
                    ? List.of(ValueAssumption.SHIP_WEAPON_FIRE_RATE)
                    : List.of());

    LoadoutWeaponDto gun =
        WeaponValues.of(
            CountedPartFixtures.gun(
                "nose", List.of(WeaponFireMode.of(entry(0, 5.0, sequence(1, 0)))), twice));

    assertThat(gun.nominalDps().total()).isEqualTo(10.0);
    assertThat(gun.nominalDpsAssumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
    assertThat(gun.fireRate()).isEqualTo(240.0);
    assertThat(gun.fireRateAssumptions()).containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
  }

  @Test
  void theRecipeView_showsTheSameDps() {
    List<GameItemWeaponMode> weapon =
        List.of(entry(0, 5.0, sequence(2, 0)), entry(1, 7.0, sequence(2, 1)));

    LoadoutWeaponDto gun = gun(weapon.toArray(GameItemWeaponMode[]::new));

    assertThat(BlueprintWeaponModeDto.of(weapon))
        .allSatisfy(mode -> {
          assertThat(mode.nominalDps()).isEqualTo(gun.nominalDps().total());
          assertThat(mode.nominalDpsAssumptions()).isEqualTo(gun.nominalDpsAssumptions());
        });
  }

  private static @NotNull LoadoutWeaponDto gun(@NotNull GameItemWeaponMode... entries) {
    return WeaponValues.of(
        CountedPartFixtures.gun(
            "nose", Arrays.stream(entries).map(WeaponFireMode::of).toList(), QualityEffect.NONE));
  }

  private static @NotNull GameItemWeaponMode entry(
      int position, double damage, WeaponSequence sequence) {
    return PartValueFixtures.sequence(
        position, PartValueFixtures.damage(damage, 0.0), 120.0, sequence);
  }

  /**
   * Builds the part of a sequence that fires one step per second.
   *
   * @param length the steps of the whole sequence
   * @param position the step
   * @return the part
   */
  private static @NotNull WeaponSequence sequence(int length, int position) {
    return new WeaponSequence(
        WeaponSequenceMode.LOOPING,
        length,
        List.of(new WeaponSequenceStep(position, 60.0, WeaponDelayUnit.RPM, 1, true)));
  }
}
