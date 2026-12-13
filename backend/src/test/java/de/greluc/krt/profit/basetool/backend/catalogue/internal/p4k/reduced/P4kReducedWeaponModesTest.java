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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** A weapon's base values per fire mode and ammunition (REQ-P4K-030, ADR-0448). */
class P4kReducedWeaponModesTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final String WEAPON = "00000000-0000-4000-8000-000000004005";

  private static final String OTHER_WEAPON = "00000000-0000-4000-8000-000000004006";

  private final P4kReducedWeaponModes modes = new P4kReducedWeaponModes();

  /**
   * A {@code nominalBullet} combat base with energy damage only and a launcher multiplier of one.
   */
  @NotNull
  private static ObjectNode bullet(
      int modeIndex,
      @Nullable String action,
      @Nullable Long ammunition,
      int pellets,
      double energy,
      double fireRate) {
    ObjectNode values = MAPPER.createObjectNode();
    values.put("fireRateRpm", fireRate).put("projectilesPerDischarge", pellets);
    values.putObject("launcherDamageMultiplier").put("type", "f32").put("finite", 1.0);
    values
        .putObject("damage")
        .putObject("perProjectile")
        .put("physical", 0.0)
        .put("energy", energy);
    return base(modeIndex, action, ammunition, "nominalBullet", values);
  }

  @NotNull
  private static ObjectNode base(
      int modeIndex,
      @Nullable String action,
      @Nullable Long ammunition,
      @NotNull String model,
      @NotNull ObjectNode values) {
    ObjectNode row = MAPPER.createObjectNode().put("modeIndex", modeIndex);
    if (action != null) {
      row.put("actionSourceValueOrdinal", action);
    }
    if (ammunition != null) {
      row.put("ammunitionRecordIndex", ammunition);
    }
    row.putObject("model").put("type", model).set("values", values);
    return row;
  }

  @NotNull
  private static ObjectNode selection(
      @NotNull String action, @NotNull String type, @Nullable String role) {
    ObjectNode row = MAPPER.createObjectNode().put("actionSourceValueOrdinal", action);
    ObjectNode selection = row.putObject("selection").put("type", type);
    if (role != null) {
      selection.put("role", role);
    }
    return row;
  }

  @Test
  void aConditionalModeWithTwoAmmunitions_listsEachAmmunitionThePrimaryFirst() {
    modes.acceptBase(WEAPON, bullet(0, "20", 2L, 1, 50, 200));
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 8, 5.75, 385));
    modes.acceptSelection(WEAPON, selection("20", "selected", "secondary"));
    modes.acceptSelection(WEAPON, selection("10", "selectedLinkedMagazine", "primary"));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.CONDITIONAL)))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.CONDITIONAL, WeaponAmmunitionRole.PRIMARY, 8, 5.75, 385.0),
            new FireMode(
                0, WeaponFireModeKind.CONDITIONAL, WeaponAmmunitionRole.SECONDARY, 1, 50.0, 200.0));
  }

  @Test
  void aDeclaredPrimaryAmmunition_isPrimaryWithoutARole() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 20, 600));
    modes.acceptSelection(WEAPON, selection("10", "declaredPrimary", null));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SINGLE)))
        .extracting(FireMode::ammunitionRole)
        .containsExactly(WeaponAmmunitionRole.PRIMARY);
  }

  @Test
  void anAmmunitionWithoutARole_comesAfterTheOnesWithARole() {
    modes.acceptBase(WEAPON, bullet(0, "30", 3L, 1, 10, 100));
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 20, 100));
    modes.acceptSelection(WEAPON, selection("10", "selected", "secondary"));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.CONDITIONAL)))
        .extracting(FireMode::ammunitionRole, FireMode::damagePerPellet)
        .containsExactly(tuple(WeaponAmmunitionRole.SECONDARY, 20.0), tuple(null, 10.0));
  }

  @Test
  void identicalRowsOfAParallelMode_addUpTheirPellets() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.PARALLEL)))
        .containsExactly(new FireMode(0, WeaponFireModeKind.PARALLEL, null, 2, 30.0, 120.0));
  }

  @Test
  void identicalRowsOfASequence_areOneEntry() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SEQUENCE)))
        .containsExactly(new FireMode(0, WeaponFireModeKind.SEQUENCE, null, 1, 30.0, 120.0));
  }

  @Test
  void differentRowsOfOneAmmunition_areOneEntryEach() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 45, 60));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.PARALLEL)))
        .extracting(FireMode::pellets, FireMode::damagePerPellet, FireMode::fireRate)
        .containsExactly(tuple(1, 30.0, 120.0), tuple(1, 45.0, 60.0));
  }

  @Test
  void aChargedMode_isOneEntryWithoutValues() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 13, 800));
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 30, 120));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.CHARGED)))
        .containsExactly(
            new FireMode(0, WeaponFireModeKind.RAPID, null, 1, 13.0, 800.0),
            new FireMode(1, WeaponFireModeKind.CHARGED, null, null, null, null));
  }

  @Test
  void aModeWithoutANominalBullet_isOneEntryWithoutValuesInItsSlot() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600));
    modes.acceptBase(WEAPON, base(1, "11", 1L, "burst", MAPPER.createObjectNode()));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.BURST)))
        .containsExactly(
            new FireMode(0, WeaponFireModeKind.RAPID, null, 1, 30.0, 600.0),
            new FireMode(1, WeaponFireModeKind.BURST, null, null, null, null));
  }

  @Test
  void damagePerPellet_isTheSumOfTheStatedChannelsTimesTheLauncherMultiplier() {
    ObjectNode values = MAPPER.createObjectNode().put("projectilesPerDischarge", 1);
    values.putObject("launcherDamageMultiplier").put("type", "f32").put("finite", 2.0);
    values.putObject("damage").putObject("perProjectile").put("physical", 2.5).put("energy", 10.0);
    modes.acceptBase(WEAPON, base(0, "10", 1L, "nominalBullet", values));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SINGLE)))
        .extracting(FireMode::damagePerPellet, FireMode::fireRate)
        .containsExactly(tuple(25.0, null));
  }

  @Test
  void valuesThatAreZeroOrWithoutAMultiplier_areUnstated() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    ObjectNode values =
        MAPPER.createObjectNode().put("projectilesPerDischarge", 0).put("fireRateRpm", 0);
    values.putObject("damage").putObject("perProjectile").put("energy", 40.0);
    modes.acceptBase(WEAPON, base(1, "11", 1L, "nominalBullet", values));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SINGLE, WeaponFireModeKind.SINGLE)))
        .last()
        .isEqualTo(new FireMode(1, WeaponFireModeKind.SINGLE, null, null, null, null));
  }

  @Test
  void aWeaponNoneOfWhoseModesStatesAValue_listsNone() {
    modes.acceptBase(WEAPON, base(0, "10", null, "beam", MAPPER.createObjectNode()));
    modes.acceptBase(WEAPON, base(1, "11", 1L, "burst", MAPPER.createObjectNode()));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.BEAM, WeaponFireModeKind.BURST)))
        .isNull();
  }

  @Test
  void aWeaponWithoutAFireMode_listsNone() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));

    assertThat(modes.build(WEAPON, List.of())).isNull();
  }

  @Test
  void anotherWeaponsRows_doNotCount() {
    modes.acceptBase(OTHER_WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptSelection(OTHER_WEAPON, selection("10", "selected", "primary"));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SINGLE))).isNull();
  }
}
