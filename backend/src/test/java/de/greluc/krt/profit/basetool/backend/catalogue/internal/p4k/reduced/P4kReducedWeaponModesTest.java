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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFireModes.baseValues;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SequenceDps;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponCharge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFalloff;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponHeat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponPenetration;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.Beam;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** A weapon's base values per fire mode and ammunition (REQ-P4K-030, ADR-0449). */
class P4kReducedWeaponModesTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final String WEAPON = "00000000-0000-4000-8000-000000004005";

  private static final String OTHER_WEAPON = "00000000-0000-4000-8000-000000004006";

  private final P4kReducedWeaponModes modes = new P4kReducedWeaponModes();

  /**
   * Builds the entries of a weapon without their details.
   *
   * @param weapon the weapon
   * @param kinds the kinds of its fire modes
   * @param tools the tool values by slot
   * @return the entries, or {@code null}
   */
  @Nullable
  private List<FireMode> built(
      @NotNull String weapon,
      @NotNull List<WeaponFireModeKind> kinds,
      @NotNull Map<Integer, P4kItemStats.Tool> tools) {
    return baseValues(modes.build(weapon, kinds, tools));
  }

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
    values.putObject("damage").set("perProjectile", channels(energy, 0));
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

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.CONDITIONAL), Map.of()))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.PRIMARY,
                8,
                5.75,
                385.0,
                null,
                null,
                null,
                null),
            new FireMode(
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.SECONDARY,
                1,
                50.0,
                200.0,
                null,
                null,
                null,
                null));
  }

  @Test
  void aToolBeamSlot_carriesItsToolValues_andAWeaponWithOnlyToolValuesListsItsModes() {
    P4kItemStats.Tool gathering = new P4kItemStats.Tool(null, null, null, null, 4.0);

    assertThat(
            built(
                WEAPON,
                List.of(WeaponFireModeKind.BEAM, WeaponFireModeKind.GATHERING),
                Map.of(1, gathering)))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.BEAM, null, null, null, null, null, null, null, null),
            new FireMode(
                1,
                WeaponFireModeKind.GATHERING,
                null,
                null,
                null,
                null,
                null,
                gathering,
                null,
                null));
  }

  @Test
  void aDeclaredPrimaryAmmunition_isPrimaryWithoutARole() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 20, 600));
    modes.acceptSelection(WEAPON, selection("10", "declaredPrimary", null));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.SINGLE), Map.of()))
        .extracting(FireMode::ammunitionRole)
        .containsExactly(WeaponAmmunitionRole.PRIMARY);
  }

  @Test
  void anAmmunitionWithoutARole_comesAfterTheOnesWithARole() {
    modes.acceptBase(WEAPON, bullet(0, "30", 3L, 1, 10, 100));
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 20, 100));
    modes.acceptSelection(WEAPON, selection("10", "selected", "secondary"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.CONDITIONAL), Map.of()))
        .extracting(FireMode::ammunitionRole, FireMode::damagePerPellet)
        .containsExactly(tuple(WeaponAmmunitionRole.SECONDARY, 20.0), tuple(null, 10.0));
  }

  @Test
  void identicalRowsOfAParallelMode_addUpTheirPellets() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.PARALLEL), Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.PARALLEL, null, 2, 30.0, 120.0, null, null, null, null));
  }

  @Test
  void identicalRowsOfASequence_areOneEntry() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.SEQUENCE), Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.SEQUENCE, null, 1, 30.0, 120.0, null, null, null, null));
  }

  @Test
  void differentRowsOfOneAmmunition_areOneEntryEach() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 45, 60));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.PARALLEL), Map.of()))
        .extracting(FireMode::pellets, FireMode::damagePerPellet, FireMode::fireRate)
        .containsExactly(tuple(1, 30.0, 120.0), tuple(1, 45.0, 60.0));
  }

  /**
   * The {@code charge} row of a charged mode, linking the shot it charges.
   *
   * @param modeIndex the mode's slot
   * @param shot the source ordinal of the shot, or {@code null}
   * @param damageMultiplier the damage multiplier at full charge, or {@code null}
   * @return the row
   */
  @NotNull
  private static ObjectNode charge(
      int modeIndex, @Nullable String shot, @Nullable Double damageMultiplier) {
    ObjectNode values = MAPPER.createObjectNode();
    values.putObject("chargeTime").put("type", "f32").put("finite", 2.0);
    if (shot != null) {
      values.put("actionSourceValueOrdinal", shot);
    }
    if (damageMultiplier != null) {
      values
          .putObject("maxChargeModifier")
          .putObject("damageMultiplier")
          .put("type", "f32")
          .put("finite", damageMultiplier);
    }
    return base(modeIndex, "99", null, "charge", values);
  }

  @Test
  void aChargedMode_listsTheShotItChargesAtFullCharge_withoutAFireRate() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 13, 800));
    modes.acceptBase(WEAPON, charge(1, "11", 1.5));
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 30, 120));

    assertThat(
            built(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.CHARGED), Map.of()))
        .containsExactly(
            new FireMode(0, WeaponFireModeKind.RAPID, null, 1, 13.0, 800.0, null, null, null, null),
            new FireMode(
                1, WeaponFireModeKind.CHARGED, null, 1, 45.0, null, null, null, null, null));
  }

  @Test
  void aChargedMode_takesTheRoleOfTheShotsAmmunition() {
    modes.acceptBase(WEAPON, charge(0, "11", 2.0));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));
    modes.acceptSelection(WEAPON, selection("11", "selectedLinkedMagazine", "primary"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.CHARGED), Map.of()))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.CHARGED,
                WeaponAmmunitionRole.PRIMARY,
                1,
                60.0,
                null,
                null,
                null,
                null,
                null));
  }

  @Test
  void aChargedModeWithoutACharge_isOneEntryWithoutValues() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 13, 800));
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 30, 120));

    assertThat(
            built(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.CHARGED), Map.of()))
        .last()
        .isEqualTo(
            new FireMode(
                1, WeaponFireModeKind.CHARGED, null, null, null, null, null, null, null, null));
  }

  @Test
  void aChargeWithoutAMultiplierOrAShot_isOneEntryWithoutValues() {
    modes.acceptBase(WEAPON, charge(0, "11", null));
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, charge(1, null, 1.5));
    modes.acceptBase(WEAPON, bullet(1, "12", 1L, 1, 30, 120));
    modes.acceptBase(WEAPON, bullet(2, "13", 1L, 1, 10, 60));

    assertThat(
            built(
                WEAPON,
                List.of(
                    WeaponFireModeKind.CHARGED,
                    WeaponFireModeKind.CHARGED,
                    WeaponFireModeKind.SINGLE),
                Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.CHARGED, null, null, null, null, null, null, null, null),
            new FireMode(
                1, WeaponFireModeKind.CHARGED, null, null, null, null, null, null, null, null),
            new FireMode(
                2, WeaponFireModeKind.SINGLE, null, 1, 10.0, 60.0, null, null, null, null));
  }

  @Test
  void aChargedBurst_listsTheBurstAtFullCharge() {
    ObjectNode burst = bullet(0, "11", 1L, 2, 20, 600);
    ((ObjectNode) burst.get("model")).put("type", "burst");
    modes.acceptBase(WEAPON, charge(0, "11", 1.25));
    modes.acceptBase(WEAPON, burst);

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.CHARGED), Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.CHARGED, null, 2, 25.0, null, null, null, null, null));
  }

  @Test
  void aBurst_statesItsValuesWithTheRateWithinTheBurst() {
    ObjectNode burst = bullet(0, "10", 1L, 1, 40, 900);
    ((ObjectNode) burst.get("model")).put("type", "burst");
    ((ObjectNode) burst.get("model").get("values")).put("shotCount", 3);
    modes.acceptBase(WEAPON, burst);

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BURST), Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.BURST, null, 1, 40.0, 900.0, null, null, null, null));
  }

  @Test
  void aBurstOfAProjectileWithoutDamage_statesOnlyItsRate() {
    ObjectNode values = MAPPER.createObjectNode().put("fireRateRpm", 300);
    modes.acceptBase(WEAPON, base(0, "10", null, "burst", values));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BURST), Map.of()))
        .containsExactly(
            new FireMode(
                0, WeaponFireModeKind.BURST, null, null, null, 300.0, null, null, null, null));
  }

  @Test
  void aModeWithoutValues_isOneEntryWithoutValuesInItsSlot() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600));
    modes.acceptBase(WEAPON, base(1, "11", null, "beam", MAPPER.createObjectNode()));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.BEAM), Map.of()))
        .containsExactly(
            new FireMode(0, WeaponFireModeKind.RAPID, null, 1, 30.0, 600.0, null, null, null, null),
            new FireMode(
                1, WeaponFireModeKind.BEAM, null, null, null, null, null, null, null, null));
  }

  /**
   * A {@code beam} combat base of one weapon component.
   *
   * @param modeIndex the mode's slot
   * @param component the component's ordinal, or {@code null}
   * @param action the source ordinal of the beam node the row names
   * @return the row
   */
  @NotNull
  private static ObjectNode beamBase(
      int modeIndex, @Nullable Integer component, @NotNull String action) {
    ObjectNode row = base(modeIndex, action, null, "beam", MAPPER.createObjectNode());
    if (component != null) {
      row.put("componentOrdinal", component);
    }
    return row;
  }

  /**
   * A {@code configurations.weaponActions} row of one component holding one beam node.
   *
   * @param component the component's ordinal, or {@code null}
   * @param ordinal the beam node's source ordinal
   * @param beam the beam node's {@code kind.value}
   * @return the row
   */
  @NotNull
  private static ObjectNode beamActions(
      @Nullable Integer component, @NotNull String ordinal, @NotNull ObjectNode beam) {
    ObjectNode row = MAPPER.createObjectNode();
    if (component != null) {
      row.put("componentOrdinal", component);
    }
    ObjectNode node = row.putArray("actionNodes").addObject().put("sourceValueOrdinal", ordinal);
    node.putObject("kind").put("type", "beam").set("value", beam);
    return row;
  }

  /**
   * A beam node's {@code kind.value} stating its damage in damage points per second.
   *
   * @param payload the {@code damagePerSecond} payload type
   * @param inputs the payload's value, or {@code null} for a payload without one
   * @return the value
   */
  @NotNull
  private static ObjectNode beam(@NotNull String payload, @Nullable ObjectNode inputs) {
    ObjectNode beam = MAPPER.createObjectNode().put("damagePerSecondUnit", "damagePointsPerSecond");
    ObjectNode damage =
        beam.putObject("damagePerSecond").put("sourceType", "DamageInfo").put("type", payload);
    if (inputs != null) {
      damage.set("value", inputs);
    }
    return beam;
  }

  /**
   * The six damage-type cells of a damage: energy and distortion as given, the other four zero.
   *
   * @param energy the energy damage
   * @param distortion the distortion damage
   * @return the cells by the name of their type
   */
  @NotNull
  private static ObjectNode channels(double energy, double distortion) {
    ObjectNode channels = MAPPER.createObjectNode();
    for (String channel : List.of("physical", "thermal", "biochemical", "stun")) {
      channels.putObject(channel).put("type", "f32").put("finite", 0.0);
    }
    channels.putObject("energy").put("type", "f32").put("finite", energy);
    channels.putObject("distortion").put("type", "f32").put("finite", distortion);
    return channels;
  }

  @Test
  void aBeamMode_takesTheSummedChannelsOfTheBeamNodeItNames_asItsDamagePerSecond() {
    modes.acceptActions(WEAPON, beamActions(3, "11", beam("channels", channels(1500, 250))));
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of()))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.BEAM,
                null,
                null,
                null,
                null,
                new Beam(1750.0, null, null),
                null,
                null,
                null));
  }

  @Test
  void aBeamOfDamageParameters_takesTheirTotalAsItsDamagePerSecond() {
    ObjectNode parameters = MAPPER.createObjectNode();
    parameters.putObject("damageTotal").put("type", "f32").put("finite", 420.0);
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));
    modes.acceptActions(WEAPON, beamActions(3, "11", beam("parameters", parameters)));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of()))
        .extracting(FireMode::beam, FireMode::damagePerPellet, FireMode::fireRate)
        .containsExactly(tuple(new Beam(420.0, null, null), null, null));
  }

  @Test
  void aBeamRowWhoseNodeIsNotThere_isOneEntryWithoutValues() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600));
    modes.acceptBase(WEAPON, beamBase(1, 3, "12"));
    modes.acceptBase(WEAPON, beamBase(2, 4, "11"));
    modes.acceptActions(WEAPON, beamActions(3, "11", beam("channels", channels(1500, 0))));

    assertThat(
            built(
                WEAPON,
                List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.BEAM, WeaponFireModeKind.BEAM),
                Map.of()))
        .containsExactly(
            new FireMode(0, WeaponFireModeKind.RAPID, null, 1, 30.0, 600.0, null, null, null, null),
            new FireMode(
                1, WeaponFireModeKind.BEAM, null, null, null, null, null, null, null, null),
            new FireMode(
                2, WeaponFireModeKind.BEAM, null, null, null, null, null, null, null, null));
  }

  @Test
  void aBeamWithoutAPayload_orOfAnotherPayloadOrUnit_statesNoDamage() {
    ObjectNode absent =
        MAPPER.createObjectNode().put("damagePerSecondUnit", "damagePointsPerSecond");
    ObjectNode otherUnit = beam("channels", channels(1500, 0)).put("damagePerSecondUnit", "other");
    modes.acceptActions(WEAPON, beamActions(0, "10", absent));
    modes.acceptActions(WEAPON, beamActions(1, "10", beam("authored", null)));
    modes.acceptActions(WEAPON, beamActions(2, "10", beam("base", null)));
    modes.acceptActions(WEAPON, beamActions(3, "10", otherUnit));
    for (int component = 0; component < 4; component++) {
      modes.acceptBase(WEAPON, beamBase(component, component, "10"));
    }

    assertThat(
            built(
                WEAPON,
                List.of(
                    WeaponFireModeKind.BEAM,
                    WeaponFireModeKind.BEAM,
                    WeaponFireModeKind.BEAM,
                    WeaponFireModeKind.BEAM),
                Map.of()))
        .isNull();
  }

  @Test
  void aBeamWithAnUnstatedOrNegativeChannel_orNoDamage_statesNone() {
    ObjectNode missing = channels(1500, 0);
    missing.remove("stun");
    ObjectNode negative = channels(1500, 0);
    negative.putObject("thermal").put("type", "f32").put("finite", -10.0);
    modes.acceptActions(WEAPON, beamActions(0, "10", beam("channels", missing)));
    modes.acceptActions(WEAPON, beamActions(1, "10", beam("channels", negative)));
    modes.acceptActions(WEAPON, beamActions(2, "10", beam("channels", channels(0, 0))));
    for (int component = 0; component < 3; component++) {
      modes.acceptBase(WEAPON, beamBase(component, component, "10"));
    }

    assertThat(
            built(
                WEAPON,
                List.of(WeaponFireModeKind.BEAM, WeaponFireModeKind.BEAM, WeaponFireModeKind.BEAM),
                Map.of()))
        .isNull();
  }

  @Test
  void identicalBeamsOfAParallelMode_addUpTheirDamagePerSecond() {
    modes.acceptActions(WEAPON, beamActions(null, "11", beam("channels", channels(400, 0))));
    modes.acceptActions(WEAPON, beamActions(null, "12", beam("channels", channels(400, 0))));
    modes.acceptBase(WEAPON, beamBase(0, null, "11"));
    modes.acceptBase(WEAPON, beamBase(0, null, "12"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.PARALLEL), Map.of()))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.PARALLEL,
                null,
                null,
                null,
                null,
                new Beam(800.0, null, null),
                null,
                null,
                null));
  }

  /**
   * Adds a damage range in metres to a beam node's {@code kind.value}, as a sourced cell.
   *
   * @param beam the beam node's {@code kind.value}
   * @param field the range's field
   * @param unit the unit the range is stated in
   * @param metres the range
   * @return {@code beam}
   */
  @NotNull
  private static ObjectNode withRange(
      @NotNull ObjectNode beam, @NotNull String field, @NotNull String unit, double metres) {
    ObjectNode cell = beam.putObject(field).put("state", "present");
    cell.putObject("value").put("type", "f32").put("finite", metres);
    cell.put("containsEncryptedSource", false);
    beam.put(field + "Unit", unit);
    return beam;
  }

  /**
   * Adds both damage ranges in metres to a beam node's {@code kind.value}.
   *
   * @param beam the beam node's {@code kind.value}
   * @param full the full-damage range
   * @param zero the zero-damage range
   * @return {@code beam}
   */
  @NotNull
  private static ObjectNode ranged(@NotNull ObjectNode beam, double full, double zero) {
    return withRange(
        withRange(beam, "fullDamageRange", "metres", full), "zeroDamageRange", "metres", zero);
  }

  @Test
  void aBeamMode_takesTheDamageRangesOfTheBeamNodeItNames() {
    modes.acceptActions(
        WEAPON, beamActions(3, "11", ranged(beam("channels", channels(1500, 250)), 60, 180)));
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of()))
        .containsExactly(
            new FireMode(
                0,
                WeaponFireModeKind.BEAM,
                null,
                null,
                null,
                null,
                new Beam(1750.0, 60.0, 180.0),
                null,
                null,
                null));
  }

  @Test
  void aBeamRangeInAnotherUnit_orNotPositive_orAbsent_isUnstated() {
    ObjectNode otherUnit =
        withRange(beam("channels", channels(1500, 0)), "fullDamageRange", "feet", 60);
    ObjectNode zero =
        withRange(beam("channels", channels(1500, 0)), "fullDamageRange", "metres", 0);
    ObjectNode zeroOnly =
        withRange(beam("channels", channels(1500, 0)), "zeroDamageRange", "metres", 25);
    modes.acceptActions(WEAPON, beamActions(0, "10", otherUnit));
    modes.acceptActions(WEAPON, beamActions(1, "10", zero));
    modes.acceptActions(WEAPON, beamActions(2, "10", zeroOnly));
    for (int component = 0; component < 3; component++) {
      modes.acceptBase(WEAPON, beamBase(component, component, "10"));
    }

    assertThat(
            built(
                WEAPON,
                List.of(WeaponFireModeKind.BEAM, WeaponFireModeKind.BEAM, WeaponFireModeKind.BEAM),
                Map.of()))
        .extracting(FireMode::beam)
        .containsExactly(
            new Beam(1500.0, null, null),
            new Beam(1500.0, null, null),
            new Beam(1500.0, null, 25.0));
  }

  @Test
  void rangesWhoseZeroDamageRangeLiesBelowTheFullOne_stateNeither() {
    modes.acceptActions(
        WEAPON, beamActions(3, "11", ranged(beam("channels", channels(1500, 0)), 180, 60)));
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of()))
        .extracting(FireMode::beam)
        .containsExactly(new Beam(1500.0, null, null));
  }

  @Test
  void aBeamWithRangesButNoDamage_statesItsRanges() {
    ObjectNode noDamage =
        ranged(
            MAPPER.createObjectNode().put("damagePerSecondUnit", "damagePointsPerSecond"), 10, 10);
    modes.acceptActions(WEAPON, beamActions(3, "11", noDamage));
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of()))
        .extracting(FireMode::beam)
        .containsExactly(new Beam(null, 10.0, 10.0));
  }

  @Test
  void identicalBeamsOfAParallelMode_keepTheRangesOfOne() {
    modes.acceptActions(
        WEAPON, beamActions(null, "11", ranged(beam("channels", channels(400, 0)), 45, 135)));
    modes.acceptActions(
        WEAPON, beamActions(null, "12", ranged(beam("channels", channels(400, 0)), 45, 135)));
    modes.acceptBase(WEAPON, beamBase(0, null, "11"));
    modes.acceptBase(WEAPON, beamBase(0, null, "12"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.PARALLEL), Map.of()))
        .extracting(FireMode::beam)
        .containsExactly(new Beam(800.0, 45.0, 135.0));
  }

  @Test
  void anotherWeaponsBeamNode_doesNotCount() {
    modes.acceptActions(OTHER_WEAPON, beamActions(3, "11", beam("channels", channels(1500, 0))));
    modes.acceptBase(WEAPON, beamBase(0, 3, "11"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM), Map.of())).isNull();
  }

  @Test
  void damagePerPellet_isTheSumOfTheSixChannelsTimesTheLauncherMultiplier() {
    ObjectNode values = MAPPER.createObjectNode().put("projectilesPerDischarge", 1);
    values.putObject("launcherDamageMultiplier").put("type", "f32").put("finite", 2.0);
    values.putObject("damage").set("perProjectile", channels(10, 2.5));
    modes.acceptBase(WEAPON, base(0, "10", 1L, "nominalBullet", values));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.SINGLE), Map.of()))
        .extracting(FireMode::damagePerPellet, FireMode::fireRate)
        .containsExactly(tuple(25.0, null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"nominalBullet", "burst"})
  void aProjectileWithAnUnstatedOrNegativeChannel_statesNoDamage_andKeepsItsOtherValues(
      String model) {
    ObjectNode lacking = channels(30, 0);
    lacking.remove("stun");
    ObjectNode absent = channels(30, 0);
    absent.putObject("stun").put("state", "absent").put("containsEncryptedSource", false);
    ObjectNode stored = channels(30, 0);
    stored.putObject("stun").put("state", "null").put("containsEncryptedSource", false);
    ObjectNode negative = channels(30, 0);
    negative.putObject("thermal").put("type", "f32").put("finite", -10.0);
    List<ObjectNode> damages = List.of(lacking, absent, stored, negative);
    for (int mode = 0; mode < damages.size(); mode++) {
      ObjectNode row = bullet(mode, "10", 1L, 2, 30, 600);
      ((ObjectNode) row.get("model")).put("type", model);
      ((ObjectNode) row.at("/model/values/damage")).set("perProjectile", damages.get(mode));
      modes.acceptBase(WEAPON, row);
    }

    assertThat(
            modes.build(
                WEAPON, Collections.nCopies(damages.size(), WeaponFireModeKind.SINGLE), Map.of()))
        .hasSize(damages.size())
        .allSatisfy(mode -> {
          assertThat(mode.damagePerPellet()).isNull();
          assertThat(mode.pellets()).isEqualTo(2);
          assertThat(mode.fireRate()).isEqualTo(600.0);
          assertThat(mode.details()).isNull();
        });
  }

  @Test
  void theNominalFlightDistance_isTheEntrysFlightDistance_andAChargedShotKeepsIt() {
    ObjectNode rapid = bullet(0, "10", 1L, 1, 13, 800);
    ((ObjectNode) rapid.get("model").get("values"))
        .putObject("nominalFlightDistance")
        .put("type", "f64")
        .put("finite", 1200.0);
    ObjectNode shot = bullet(1, "11", 1L, 1, 30, 120);
    ((ObjectNode) shot.get("model").get("values"))
        .putObject("nominalFlightDistance")
        .put("type", "f64")
        .put("finite", 900.0);
    modes.acceptBase(WEAPON, rapid);
    modes.acceptBase(WEAPON, charge(1, "11", 1.5));
    modes.acceptBase(WEAPON, shot);

    assertThat(
            built(WEAPON, List.of(WeaponFireModeKind.RAPID, WeaponFireModeKind.CHARGED), Map.of()))
        .extracting(FireMode::flightDistance)
        .containsExactly(1200.0, 900.0);
  }

  @Test
  void anUnreadableOrNotPositiveFlightDistance_isUnstated() {
    ObjectNode unreadable = bullet(0, "10", 1L, 1, 13, 800);
    ((ObjectNode) unreadable.get("model").get("values"))
        .putObject("nominalFlightDistance")
        .put("state", "unreadable")
        .put("containsEncryptedSource", false);
    ObjectNode zero = bullet(1, "11", 1L, 1, 30, 120);
    ((ObjectNode) zero.get("model").get("values")).put("nominalFlightDistance", 0.0);
    modes.acceptBase(WEAPON, unreadable);
    modes.acceptBase(WEAPON, zero);

    assertThat(
            built(WEAPON, List.of(WeaponFireModeKind.SINGLE, WeaponFireModeKind.SINGLE), Map.of()))
        .extracting(FireMode::flightDistance)
        .containsExactly(null, null);
  }

  @Test
  void valuesThatAreZeroOrWithoutAMultiplier_areUnstated() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    ObjectNode values =
        MAPPER.createObjectNode().put("projectilesPerDischarge", 0).put("fireRateRpm", 0);
    values.putObject("damage").putObject("perProjectile").put("energy", 40.0);
    modes.acceptBase(WEAPON, base(1, "11", 1L, "nominalBullet", values));

    assertThat(
            built(WEAPON, List.of(WeaponFireModeKind.SINGLE, WeaponFireModeKind.SINGLE), Map.of()))
        .last()
        .isEqualTo(
            new FireMode(
                1, WeaponFireModeKind.SINGLE, null, null, null, null, null, null, null, null));
  }

  @Test
  void aWeaponNoneOfWhoseModesStatesAValue_listsNone() {
    modes.acceptBase(WEAPON, base(0, "10", null, "beam", MAPPER.createObjectNode()));
    modes.acceptBase(WEAPON, base(1, "11", 1L, "burst", MAPPER.createObjectNode()));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.BEAM, WeaponFireModeKind.BURST), Map.of()))
        .isNull();
  }

  @Test
  void aWeaponWithoutAFireMode_listsNone() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 120));

    assertThat(built(WEAPON, List.of(), Map.of())).isNull();
  }

  @Test
  void anotherWeaponsRows_doNotCount() {
    modes.acceptBase(OTHER_WEAPON, bullet(0, "10", 1L, 1, 30, 120));
    modes.acceptSelection(OTHER_WEAPON, selection("10", "selected", "primary"));

    assertThat(built(WEAPON, List.of(WeaponFireModeKind.SINGLE), Map.of())).isNull();
  }

  @Test
  void aBurst_statesItsTimingAndItsDamagePerType() {
    ObjectNode burst = bullet(0, "10", 1L, 1, 40, 900);
    ((ObjectNode) burst.get("model")).put("type", "burst");
    ObjectNode values = (ObjectNode) burst.get("model").get("values");
    values.put("shotCount", 3).put("cooldownTime", 0.0);
    values.putObject("launcherDamageMultiplier").put("type", "f32").put("finite", 2.0);
    modes.acceptBase(WEAPON, burst);

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.BURST), Map.of()))
        .extracting(FireMode::details)
        .containsExactly(
            new WeaponModeDetails(
                new DamageByType(0.0, 80.0, 0.0, 0.0, 0.0, 0.0),
                new WeaponBurst(3, 0.0),
                null,
                null,
                null,
                null,
                null));
  }

  @Test
  void aChargedMode_statesTheChargeAndTheDamagePerTypeAtFullCharge() {
    ObjectNode charge = charge(0, "11", 1.5);
    ObjectNode values = (ObjectNode) charge.get("model").get("values");
    values.put("cooldownTime", 0.5);
    values.put("interpolateChargeBonus", true).put("fireOnlyOnFullCharge", false);
    modes.acceptBase(WEAPON, charge);
    modes.acceptBase(WEAPON, bullet(0, "11", 1L, 1, 30, 120));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.CHARGED), Map.of()))
        .extracting(FireMode::details)
        .containsExactly(
            new WeaponModeDetails(
                new DamageByType(0.0, 45.0, 0.0, 0.0, 0.0, 0.0),
                null,
                new WeaponCharge(2.0, 0.5, true, false, 1.5),
                null,
                null,
                null,
                null));
  }

  @Test
  void aChargeWithoutAMultiplier_statesItsTimingAlone_andAModeWithoutDetailsNone() {
    modes.acceptBase(WEAPON, charge(0, "11", null));
    modes.acceptBase(
        WEAPON,
        base(1, "12", 1L, "nominalBullet", MAPPER.createObjectNode().put("fireRateRpm", 60)));

    assertThat(
            modes.build(
                WEAPON, List.of(WeaponFireModeKind.CHARGED, WeaponFireModeKind.SINGLE), Map.of()))
        .extracting(FireMode::details)
        .containsExactly(
            new WeaponModeDetails(
                null, null, new WeaponCharge(2.0, null, null, null, null), null, null, null, null),
            null);
  }

  /** A bullet whose energy damage falls off after 100 metres. */
  private static final String BULLET =
      """
      {"projectileParams":{"kind":{"type":"bullet","value":{
        "penetrationParams":{"basePenetrationDistance":0.0375,"nearRadius":0.5,"farRadius":5},
        "pierceabilityParams":{"maxPenetrationThickness":0.25},
        "damageDropParams":{
          "damageDropMinDistance":{"type":"info","value":{"energy":100}},
          "damageDropPerMeter":{"type":"info","value":{"energy":0.5}},
          "damageDropMinDamage":{"type":"info","value":{"energy":10}}}}}}}
      """;

  /** A rapid action that heats up and spins up. */
  private static final String RAPID =
      """
      {"componentOrdinal":7,"actionNodes":[
        {"sourceValueOrdinal":"9","kind":{"type":"single","value":{"heatPerShot":9}}},
        {"sourceValueOrdinal":"10","kind":{"type":"rapid","value":{
          "heatPerShot":0,"spinUpTime":0.5,"spinDownTime":1.5,"fireDuringSpinUp":false}}}]}
      """;

  @Test
  void aMode_statesTheHeatOfItsAction_andTheEffectOfItsProjectile() {
    ObjectNode row = bullet(0, "10", 1L, 1, 30, 600).put("componentOrdinal", 7);
    modes.acceptBase(WEAPON, row);
    modes.acceptActions(WEAPON, MAPPER.readTree(RAPID));
    modes.acceptAmmunition(1L, MAPPER.readTree(BULLET));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.RAPID), Map.of()))
        .extracting(FireMode::details)
        .containsExactly(
            new WeaponModeDetails(
                new DamageByType(0.0, 30.0, 0.0, 0.0, 0.0, 0.0),
                null,
                null,
                new WeaponHeat(0.0, 0.5, 1.5, false),
                new WeaponPenetration(0.0375, 0.5, 5.0, 0.25),
                new WeaponFalloff(energy(100), energy(0.5), energy(10)),
                null));
    assertThat(modes.ammunition(WEAPON)).containsExactly(1L);
  }

  @Test
  void aProjectileWithoutAFalloff_keepsItsDamage_andOneWithoutADefinitionStatesNoEffect() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600));
    modes.acceptBase(WEAPON, bullet(1, "11", 2L, 1, 30, 600));
    modes.acceptAmmunition(
        1L,
        MAPPER.readTree(
            "{\"projectileParams\":{\"kind\":{\"value\":{\"damageDropParams\":null}}}}"));

    assertThat(
            modes.build(
                WEAPON, List.of(WeaponFireModeKind.SINGLE, WeaponFireModeKind.SINGLE), Map.of()))
        .extracting(FireMode::details)
        .allSatisfy(details -> {
          assertThat(details.falloff()).isNull();
          assertThat(details.penetration()).isNull();
          assertThat(details.heat()).isNull();
        });
    assertThat(modes.ammunition(WEAPON)).containsExactlyInAnyOrder(1L, 2L);
  }

  @Test
  void rowsOfOneModeThatDifferInTheirHeatAlone_stayOneEntry_withoutTheHeatTheyDisagreeOn() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(0, "9", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptActions(
        WEAPON,
        MAPPER.readTree(
            """
            {"componentOrdinal":7,"actionNodes":[
              {"sourceValueOrdinal":"9","kind":{"type":"rapid","value":{
                "heatPerShot":1200,"spinUpTime":0.5,"spinDownTime":1.5,"fireDuringSpinUp":false}}},
              {"sourceValueOrdinal":"10","kind":{"type":"rapid","value":{
                "heatPerShot":0,"spinUpTime":0.5,"spinDownTime":1.5,"fireDuringSpinUp":false}}}]}
            """));

    assertThat(modes.build(WEAPON, List.of(WeaponFireModeKind.SEQUENCE), Map.of()))
        .singleElement()
        .extracting(mode -> mode.details().heat())
        .isEqualTo(new WeaponHeat(null, 0.5, 1.5, false));
  }

  /** A sequence that fires the actions 10, 11 and 10 again. */
  private static final String SEQUENCE =
      """
      {"componentOrdinal":7,"fireActions":[1,0],"actionNodes":[
        {"sourceValueOrdinal":"9","kind":{"type":"sequence","value":{"mode":"Looping",
          "sequenceEntries":[
            {"weaponAction":1,"actionSourceValueOrdinal":"10",
              "delay":{"type":"f32","finite":0.25},"unit":"Seconds","repetitions":2},
            {"weaponAction":2,"actionSourceValueOrdinal":"11",
              "delay":600,"unit":"RPM","repetitions":1},
            {"weaponAction":1,"actionSourceValueOrdinal":"10",
              "delay":0,"unit":"RPM","repetitions":1}]}}},
        {"sourceValueOrdinal":"10","kind":{"type":"single","value":{}}},
        {"sourceValueOrdinal":"11","kind":{"type":"single","value":{}}}]}
      """;

  private static final List<WeaponFireModeKind> SINGLE_THEN_SEQUENCE =
      List.of(WeaponFireModeKind.SINGLE, WeaponFireModeKind.SEQUENCE);

  @Test
  void theEntriesOfASequence_stateTheStepsThatFireThem_andAnotherModeStatesNone() {
    modes.acceptBase(WEAPON, bullet(0, "10", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(1, "10", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 40, 600).put("componentOrdinal", 7));
    modes.acceptActions(WEAPON, MAPPER.readTree(SEQUENCE));

    assertThat(modes.build(WEAPON, SINGLE_THEN_SEQUENCE, Map.of()))
        .extracting(mode -> mode.details().sequence())
        .containsExactly(
            null,
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                3,
                List.of(
                    new WeaponSequenceStep(0, 0.25, WeaponDelayUnit.SECONDS, 2, true),
                    new WeaponSequenceStep(2, 0.0, WeaponDelayUnit.RPM, 1, true))),
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                3,
                List.of(new WeaponSequenceStep(1, 600.0, WeaponDelayUnit.RPM, 1, true))));
    assertThat(modes.unreadSequences(WEAPON)).isEmpty();
  }

  @Test
  void aDelayTheCatalogueLeavesOut_staysUnstated_andIsNotReportedAsUnread() {
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 40, 600).put("componentOrdinal", 7));
    modes.acceptActions(WEAPON, MAPPER.readTree(SEQUENCE.replace("\"delay\":600,", "")));

    assertThat(modes.build(WEAPON, SINGLE_THEN_SEQUENCE, Map.of()))
        .filteredOn(mode -> mode.modeIndex() == 1)
        .singleElement()
        .extracting(mode -> mode.details().sequence().steps())
        .isEqualTo(List.of(new WeaponSequenceStep(1, null, WeaponDelayUnit.RPM, 1, true)));
    assertThat(modes.unreadSequences(WEAPON)).isEmpty();
  }

  @Test
  void stepsThatFireTheSameShot_areOneEntry_withTheStepsOfBoth() {
    modes.acceptBase(WEAPON, bullet(1, "11", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(1, "10", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptActions(WEAPON, MAPPER.readTree(SEQUENCE));

    assertThat(modes.build(WEAPON, SINGLE_THEN_SEQUENCE, Map.of()))
        .filteredOn(mode -> mode.modeIndex() == 1)
        .singleElement()
        .extracting(mode -> mode.details().sequence().steps())
        .asInstanceOf(InstanceOfAssertFactories.list(WeaponSequenceStep.class))
        .extracting(WeaponSequenceStep::position)
        .containsExactly(0, 1, 2);
  }

  @Test
  void aShotNoStepFiresItself_statesNoSteps_norDoesTheEntryItSharesWithAStep() {
    modes.acceptBase(WEAPON, bullet(1, "12", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(1, "10", 1L, 1, 30, 600).put("componentOrdinal", 7));
    modes.acceptBase(WEAPON, bullet(1, "10", 1L, 1, 40, 600).put("componentOrdinal", 8));
    modes.acceptActions(WEAPON, MAPPER.readTree(SEQUENCE));

    assertThat(modes.build(WEAPON, SINGLE_THEN_SEQUENCE, Map.of()))
        .filteredOn(mode -> mode.modeIndex() == 1)
        .hasSize(2)
        .allSatisfy(mode -> assertThat(mode.details().sequence()).isNull());
  }

  @Test
  void aSequenceOfPlainShots_hasADps() {
    assertThat(sequenceDps(plain("10"), plain("11")).total()).isCloseTo(160 / 0.7, within(1e-6));
  }

  @Test
  void aSequenceOfTwoBursts_thatFireDifferentlyOften_hasNoDps() {
    assertThat(sequenceDps(burst("10", 3), burst("11", 5))).isNull();
  }

  @Test
  void aSequenceOfABurstBesideAPlainShot_hasNoDps_inEitherOrder() {
    assertThat(sequenceDps(burst("10", 3), plain("11"))).isNull();
    assertThat(sequenceDps(plain("10"), burst("11", 3))).isNull();
  }

  @Test
  void aSequenceWithABurstThatStatesNoTiming_hasNoDps() {
    assertThat(sequenceDps(burst("10", null), burst("11", null))).isNull();
    assertThat(sequenceDps(burst("10", null), plain("11"))).isNull();
  }

  /**
   * Reads a weapon whose first fire mode is {@link #SEQUENCE} with a delay on every step and
   * computes its damage per second.
   *
   * @param rows the combat bases of the actions 10 and 11
   * @return the damage per second, or {@code null}
   */
  @Nullable
  private static NominalProjectile.Channels sequenceDps(@NotNull ObjectNode... rows) {
    P4kReducedWeaponModes read = new P4kReducedWeaponModes();
    for (ObjectNode row : rows) {
      read.acceptBase(WEAPON, row);
    }
    read.acceptActions(
        WEAPON,
        MAPPER.readTree(
            SEQUENCE
                .replace("\"fireActions\":[1,0]", "\"fireActions\":[0]")
                .replace("\"delay\":0", "\"delay\":600")));
    List<WeaponFireMode> entries =
        read.build(WEAPON, List.of(WeaponFireModeKind.SEQUENCE), Map.of()).stream()
            .map(mode ->
                new WeaponFireMode(
                    mode.modeIndex(),
                    mode.kind(),
                    mode.ammunitionRole(),
                    mode.pellets(),
                    mode.fireRate(),
                    mode.flightDistance(),
                    null,
                    null,
                    null,
                    mode.details()))
            .toList();
    assertThat(entries).hasSize(1);
    return SequenceDps.of(entries, 0, Function.identity());
  }

  /**
   * Builds the combat base of a plain shot.
   *
   * @param action the source ordinal of its action
   * @return the row
   */
  @NotNull
  private static ObjectNode plain(@NotNull String action) {
    return bullet(0, action, 1L, 1, 40, 900).put("componentOrdinal", 7);
  }

  /**
   * Builds the combat base of a burst with the values of {@link #plain}.
   *
   * @param action the source ordinal of its action
   * @param shotCount the discharges of the burst, or {@code null} when no timing is stated
   * @return the row
   */
  @NotNull
  private static ObjectNode burst(@NotNull String action, @Nullable Integer shotCount) {
    ObjectNode row = plain(action);
    ((ObjectNode) row.get("model")).put("type", "burst");
    if (shotCount != null) {
      ((ObjectNode) row.at("/model/values")).put("shotCount", shotCount);
    }
    return row;
  }

  @Test
  void aSequenceInAFormTheImportDoesNotKnow_isUnread() {
    modes.acceptActions(
        OTHER_WEAPON,
        MAPPER.readTree(
            """
            {"fireActions":[0],"actionNodes":[
              {"sourceValueOrdinal":"9","kind":{"type":"sequence","value":{"mode":"Shuffled",
                "sequenceEntries":[{"actionSourceValueOrdinal":"10",
                  "delay":{"type":"f32","finite":null},"unit":"Frames","repetitions":1.5}]}}}]}
            """));

    assertThat(modes.unreadSequences(OTHER_WEAPON))
        .containsExactlyInAnyOrder(
            "weaponActions.actionNodes.kind.value.mode",
            "weaponActions.actionNodes.kind.value.sequenceEntries.delay",
            "weaponActions.actionNodes.kind.value.sequenceEntries.unit",
            "weaponActions.actionNodes.kind.value.sequenceEntries.repetitions");
  }

  @NotNull
  private static DamageByType energy(double amount) {
    return new DamageByType(null, amount, null, null, null, null);
  }
}
