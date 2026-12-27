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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.ABSENT;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.UNREADABLE;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.component;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.encrypted;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.number;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The component rows of a reduced catalogue give the values a ship loadout adds up. */
class P4kReducedLoadoutValuesTest {

  private static final String ITEM = "00000000-0000-4000-8000-000000004448";

  private static final String RESOURCES = P4kReducedItemStats.Paths.RESOURCE_COMPONENTS;

  private final P4kReducedLoadoutValues values = new P4kReducedLoadoutValues();

  @Test
  void aMissile_statesItsDamagePerTypeAndItsRadii() {
    values.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        missile(damage("info", number(735)), number(2), number(3)));

    assertThat(read().missile())
        .isEqualTo(
            stated(new MissileValues(new DamageByType(735.0, 0.0, 0.0, 0.0, 0.0, 0.0), 2.0, 3.0)));
    assertThat(read().resourceOutput()).isNull();
  }

  @Test
  void aBomb_statesItsDamagePerTypeAndItsRadii_likeAMissile() {
    values.accept(
        P4kReducedLoadoutValues.BOMBS,
        explosive("bomb", damage("info", number(735)), number(2), number(3)));

    assertThat(read().missile())
        .isEqualTo(
            stated(new MissileValues(new DamageByType(735.0, 0.0, 0.0, 0.0, 0.0, 0.0), 2.0, 3.0)));
  }

  @Test
  void anExplosiveInTheDatasetOfTheOtherKind_statesNone() {
    values.accept(
        P4kReducedLoadoutValues.BOMBS, missile(damage("info", number(735)), number(2), number(3)));

    assertThat(read().missile()).isEqualTo(stated(null));
  }

  @Test
  void anEncryptedRadius_makesTheMissileEncrypted_andAnAbsentOneStatesNone() {
    values.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        missile(damage("info", number(1)), encrypted("2"), ABSENT));

    P4kComponentValue<MissileValues> missile = read().missile();

    assertThat(missile.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(missile.value().minRadius()).isEqualTo(2.0);
    assertThat(missile.value().maxRadius()).isNull();
    assertThat(missile.unreadable()).isEmpty();
  }

  @Test
  void aDamageOfAnotherPayload_andAnUnreadableType_areReported() {
    values.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        missile(damage("params", number(1)), number(2), number(3)));
    assertThat(read().missile().unreadable())
        .containsExactly("configuration.value.explosionParams.damage");

    P4kReducedLoadoutValues other = new P4kReducedLoadoutValues();
    other.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        missile(damage("info", text("many")), number(2), number(3)));
    assertThat(other.of(ITEM, null).missile().unreadable())
        .containsExactly("configuration.value.explosionParams.damage.value.physical");
  }

  @Test
  void anExplosiveOfAnotherKind_isNoMissile() {
    values.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        component(ITEM, 1, "configuration", cell(object("type", "\"bomb\""))));

    assertThat(read().missile()).isEqualTo(stated(null));
  }

  @Test
  void anExplosiveOfAnUnknownKind_isReported() {
    values.accept(
        P4kReducedLoadoutValues.EXPLOSIVES,
        component(ITEM, 1, "configuration", cell(object("type", "\"grenade\""))));

    assertThat(read().missile().value()).isNull();
    assertThat(read().missile().unreadable()).containsExactly("configuration.type");
  }

  @Test
  void aGeneratingComponent_statesTheAmountInTheUnitOfItsFirstFlow() {
    values.accept(
        RESOURCES,
        resources(
            generation("Power", "powerSegmentResourceUnit", "units", cell("24")),
            generation("Power", "standardResourceUnit", "standardResourceUnits", number(9)),
            generation("Coolant", "standardResourceUnit", "standardResourceUnits", number(0))));

    assertThat(read().resourceOutput())
        .isEqualTo(
            stated(
                new ResourceOutputValues(
                    24.0, ResourceFlowUnit.POWER_SEGMENT, 0.0, ResourceFlowUnit.SRU_PER_SECOND)));
  }

  @Test
  void aGenerationInAnUnknownUnit_isReported_andAComponentThatGeneratesNothingStatesNone() {
    values.accept(RESOURCES, resources(generation("Power", "wattUnit", "watts", number(5))));
    assertThat(read().resourceOutput().value()).isNull();
    assertThat(read().resourceOutput().unreadable()).containsExactly("generation.Power");

    P4kReducedLoadoutValues idle = new P4kReducedLoadoutValues();
    idle.accept(RESOURCES, resources());
    assertThat(idle.of(ITEM, null).resourceOutput()).isEqualTo(stated(null));
  }

  @Test
  void aComponent_statesItsSignatureOnlineAndTravelling_aZeroIncluded() {
    values.accept(
        RESOURCES,
        states(
            state("Idle", number(1), number(1)),
            state("Online", number(18800), number(0)),
            state("Travelling", number(20), ABSENT),
            state("Online", number(3), number(3))));

    assertThat(read().signature()).isEqualTo(stated(new SignatureValues(18800.0, 0.0, 20.0, null)));
  }

  @Test
  void aComponentWithoutTheTwoStates_statesNoSignature_andAnUnreadableOneIsReported() {
    values.accept(RESOURCES, states(state("Idle", number(1), number(1))));
    assertThat(read().signature()).isEqualTo(stated(null));

    P4kReducedLoadoutValues other = new P4kReducedLoadoutValues();
    other.accept(
        RESOURCES,
        states(state("Idle", number(1), number(1)), state("Online", UNREADABLE, number(2))));
    assertThat(other.of(ITEM, null).signature().unreadable())
        .containsExactly("states.1.signatureParams.EMSignature.nominalSignature");
  }

  @Test
  void aFlightController_statesItsSpeedAndRotationLimits() {
    values.accept(
        P4kReducedLoadoutValues.FLIGHT_CONTROL,
        component(
            ITEM,
            4,
            "scmSpeed",
            number(212),
            "maxSpeed",
            number(1200),
            "boostSpeedForward",
            number(450),
            "boostSpeedBackward",
            ABSENT,
            "maxAngularVelocity",
            cell(object("x", number(38), "y", number(110), "z", number(0)))));

    assertThat(read().flight())
        .isEqualTo(stated(new FlightValues(212.0, 1200.0, 450.0, null, 38.0, 110.0, 0.0)));
  }

  @Test
  void aFlightControllerWithoutALimit_statesNothing_andALackingFieldIsReported() {
    values.accept(
        P4kReducedLoadoutValues.FLIGHT_CONTROL,
        component(
            ITEM,
            4,
            "scmSpeed",
            ABSENT,
            "maxSpeed",
            ABSENT,
            "boostSpeedForward",
            ABSENT,
            "boostSpeedBackward",
            ABSENT,
            "maxAngularVelocity",
            ABSENT));
    assertThat(read().flight()).isEqualTo(stated(null));

    P4kReducedLoadoutValues other = new P4kReducedLoadoutValues();
    other.accept(P4kReducedLoadoutValues.FLIGHT_CONTROL, component(ITEM, 4));
    assertThat(other.of(ITEM, null).flight().unreadable()).contains("scmSpeed");
  }

  @Test
  void aTurret_statesWhetherThePilotFiresIt_andOneThatDoesNotSayNothing() {
    values.accept(
        P4kReducedLoadoutValues.TURRETS, component(ITEM, 2, "allowVehiclePilot", cell("false")));
    assertThat(read().pilotControl()).isEqualTo(stated(new PilotControlValues(false)));

    P4kReducedLoadoutValues silent = new P4kReducedLoadoutValues();
    silent.accept(P4kReducedLoadoutValues.TURRETS, component(ITEM, 2, "allowVehiclePilot", ABSENT));
    assertThat(silent.of(ITEM, null).pilotControl()).isEqualTo(stated(null));
  }

  /** The path of the amount {@link #consumption} states. */
  private static final String DRAWN_AMOUNT =
      "states.deltas.consumption.resourceAmountPerSecond.standardResourceUnits";

  @Test
  void aComponentThatDrawsInAnotherStateThanOnline_drawsAnUnstatedAmount() {
    values.accept(
        RESOURCES,
        states(
            drawing("Idle", consumption("Power", number(3))),
            drawing("Charging", consumption("Coolant", number(3)))));

    assertThat(read().unstatedDraw()).isEqualTo(stated(new UnstatedDrawValues(true, true)));
  }

  @Test
  void aComponentWhoseOnlineDrawIsUnreadable_drawsAnUnstatedAmountOfThatResourceAlone() {
    values.accept(
        RESOURCES,
        states(
            drawing(
                "Online", consumption("Power", UNREADABLE), consumption("Coolant", number(3)))));

    assertThat(read().unstatedDraw().value()).isEqualTo(new UnstatedDrawValues(true, false));
    assertThat(read().unstatedDraw().unreadable()).containsExactly(DRAWN_AMOUNT);
  }

  @Test
  void aComponentWhoseStatesAreUnreadable_mayDrawBothResources() {
    values.accept(RESOURCES, component(ITEM, 2, "states", UNREADABLE));

    assertThat(read().unstatedDraw().value()).isEqualTo(new UnstatedDrawValues(true, true));
    assertThat(read().unstatedDraw().unreadable()).containsExactly("states");
  }

  @Test
  void aComponentThatStatesItsOnlineDraw_orDrawsNothing_drawsNeitherResourceUnstated() {
    values.accept(
        RESOURCES,
        states(
            drawing("Idle", consumption("Power", number(1)), consumption("Coolant", number(1))),
            drawing("Online", consumption("Power", number(3)))));
    assertThat(read().unstatedDraw()).isEqualTo(stated(new UnstatedDrawValues(false, false)));

    P4kReducedLoadoutValues silent = new P4kReducedLoadoutValues();
    silent.accept(RESOURCES, states(drawing("Idle")));
    assertThat(silent.of(ITEM, null).unstatedDraw())
        .isEqualTo(stated(new UnstatedDrawValues(false, false)));
  }

  @Test
  void aSecondReadableDraw_doesNotStandInForAnUnreadableFirst() {
    values.accept(
        RESOURCES,
        states(
            drawing("Online", consumption("Power", UNREADABLE), consumption("Power", number(3)))));

    assertThat(read().unstatedDraw().value()).isEqualTo(new UnstatedDrawValues(true, false));
    assertThat(read().unstatedDraw().unreadable()).containsExactly(DRAWN_AMOUNT);
  }

  @Test
  void theComponentWithTheLowestOrdinal_standsForItsItem() {
    for (int ordinal : new int[] {4, 2, 7}) {
      values.accept(
          P4kReducedLoadoutValues.EXPLOSIVES,
          component(
              ITEM,
              ordinal,
              "configuration",
              configuration("missile", damage("info", number(ordinal)), number(1), number(1))));
    }

    assertThat(read().missile().value().damage().physical()).isEqualTo(2.0);
  }

  @Test
  void anotherDataset_isRefused() {
    assertThatThrownBy(() -> values.accept("items", component(ITEM, 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /**
   * Reads the item's values.
   *
   * @return the values
   */
  @NotNull
  private P4kItemLoadoutValues read() {
    return values.of(ITEM, null);
  }

  private static <V> P4kComponentValue<V> stated(V value) {
    return new P4kComponentValue<>(value, P4kValueOrigin.UNENCRYPTED, Set.of());
  }

  @NotNull
  private static JsonNode missile(
      @NotNull String damage, @NotNull String minRadius, @NotNull String maxRadius) {
    return explosive("missile", damage, minRadius, maxRadius);
  }

  @NotNull
  private static JsonNode explosive(
      @NotNull String kind,
      @NotNull String damage,
      @NotNull String minRadius,
      @NotNull String maxRadius) {
    return component(ITEM, 1, "configuration", configuration(kind, damage, minRadius, maxRadius));
  }

  @NotNull
  private static String configuration(
      @NotNull String kind,
      @NotNull String damage,
      @NotNull String minRadius,
      @NotNull String maxRadius) {
    return cell(
        object(
            "type",
            '"' + kind + '"',
            "value",
            object(
                "explosionParams",
                cell(object("damage", damage, "minRadius", minRadius, "maxRadius", maxRadius)))));
  }

  @NotNull
  private static String damage(@NotNull String type, @NotNull String physical) {
    String zero = number(0);
    return cell(
        object(
            "type",
            '"' + type + '"',
            "value",
            object(
                "physical",
                physical,
                "energy",
                zero,
                "distortion",
                zero,
                "thermal",
                zero,
                "biochemical",
                zero,
                "stun",
                zero)));
  }

  @NotNull
  private static JsonNode states(@NotNull String... states) {
    return component(ITEM, 1, "states", cell("[" + String.join(",", states) + "]"));
  }

  @NotNull
  private static String state(
      @NotNull String name, @NotNull String electromagnetic, @NotNull String infrared) {
    return cell(
        object(
            "name",
            text(name),
            "deltas",
            cell("[]"),
            "signatureParams",
            cell(
                object(
                    "EMSignature",
                    cell(object("nominalSignature", electromagnetic)),
                    "IRSignature",
                    cell(object("nominalSignature", infrared))))));
  }

  @NotNull
  private static String drawing(@NotNull String name, @NotNull String... deltas) {
    return cell(object("name", text(name), "deltas", cell("[" + String.join(",", deltas) + "]")));
  }

  @NotNull
  private static String consumption(@NotNull String resource, @NotNull String amount) {
    return object(
        "kind",
        "\"consumption\"",
        "consumption",
        cell(
            object(
                "resource",
                text(resource),
                "resourceAmountPerSecond",
                cell(
                    object("kind", "\"standardResourceUnit\"", "standardResourceUnits", amount)))));
  }

  @NotNull
  private static JsonNode resources(@NotNull String... deltas) {
    return component(
        ITEM,
        1,
        "states",
        cell(
            "["
                + object(
                    "name", text("Online"), "deltas", cell("[" + String.join(",", deltas) + "]"))
                + "]"));
  }

  @NotNull
  private static String generation(
      @NotNull String resource,
      @NotNull String kind,
      @NotNull String field,
      @NotNull String amount) {
    return object(
        "kind",
        "\"generation\"",
        "generation",
        cell(
            object(
                "resource",
                text(resource),
                "resourceAmountPerSecond",
                cell(object("kind", '"' + kind + '"', field, amount)))));
  }
}
