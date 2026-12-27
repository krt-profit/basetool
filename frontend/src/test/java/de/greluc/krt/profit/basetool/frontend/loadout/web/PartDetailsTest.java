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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.GUN;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.PDC;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.frontend.loadout.model.DamageByType;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBeamDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDamageDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDefenceDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFactDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShieldDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSignatureDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTravelDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutWeaponDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartValueLine;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartValues;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PowerPool;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipPowerPools;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SignatureValues;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponFalloff;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponHeat;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** How the stored values of a single part are written (REQ-LCALC-003). */
class PartDetailsTest {

  private static final List<ValueAssumption> RATE =
      List.of(ValueAssumption.SHIP_WEAPON_FIRE_RATE, ValueAssumption.SEQUENCE_TIMING);

  private final Quantities quantities = new Quantities(messages());
  private final PartDetails details =
      new PartDetails(quantities, new DamageTypes(messages()), messages());

  @Test
  void equalWeapons_standOnceWithTheirNumber_andNameTheModeThatCounts() {
    LoadoutValuesDto values = weapons(weapon("left"), weapon("right"));

    List<PartValues> parts = details.of(values, Locale.GERMAN);

    assertThat(parts)
        .extracting(PartValues::name, PartValues::count)
        .containsExactly(tuple("Attrition-3 Repeater", 2));
    assertThat(parts.getFirst().lines())
        .containsExactly(
            new PartValueLine("Feuermodus", "Dauerfeuer, der erste von 2", List.of()),
            new PartValueLine("Feuerrate", "750 /min", RATE),
            new PartValueLine("Flugweite", "2.400 m", List.of()),
            new PartValueLine("Hitze je Schuss", "1,5", List.of()),
            new PartValueLine("Feuert beim Hochlaufen", "Nein", List.of()),
            new PartValueLine("Schaden fällt ab", "Physisch 1.200 m", List.of()));
  }

  @Test
  void everyDamageType_isWrittenWithItsOwnAmount() {
    LoadoutValuesDto values =
        weapons(weapon("nose", new DamageByType(1.0, 2.0, 3.0, 4.0, 5.0, 6.0)));

    assertThat(details.of(values, Locale.GERMAN).getFirst().lines().getLast().text())
        .isEqualTo(
            "Physisch 1 m \u00b7 Energie 2 m \u00b7 Distortion 3 m \u00b7 Thermisch 4 m"
                + " \u00b7 Biochemisch 5 m \u00b7 Bet\u00e4ubung 6 m");
  }

  @Test
  void aBeam_namesHowFarItDoesFullDamage_andWhereItDoesNone() {
    LoadoutWeaponDto beam =
        new LoadoutWeaponDto(
            new SlotPartDto("nose", GUN),
            null,
            1,
            null,
            null,
            List.of(),
            null,
            null,
            List.of(),
            null,
            new LoadoutBeamDto(90.0, 50.0, 110.0),
            null,
            null,
            null,
            null,
            null);

    assertThat(details.of(weapons(beam), Locale.GERMAN).getFirst().lines())
        .extracting(PartValueLine::label, PartValueLine::text)
        .contains(tuple("Voller Schaden bis", "50 m"), tuple("Kein Schaden ab", "110 m"));
  }

  @Test
  void unequalOnesOfOnePart_haveKeysOfTheirOwn() {
    LoadoutValuesDto values =
        new LoadoutValuesDto(
            noValues().damage(),
            new LoadoutDefenceDto(
                null,
                List.of(
                    new LoadoutShieldDto(new SlotPartDto("left", RACK), null, List.of(delay(8.0))),
                    new LoadoutShieldDto(
                        new SlotPartDto("right", RACK), null, List.of(delay(6.0)))),
                List.of(),
                null),
            noValues().resources(),
            noValues().travel());

    assertThat(details.of(values, Locale.GERMAN))
        .extracting(PartValues::key, PartValues::count)
        .containsExactly(tuple(RACK.itemId() + "-1", 1), tuple(RACK.itemId() + "-2", 1));
  }

  @Test
  void aShieldsRanges_shareOneLinePerValue_andCarryTheirAssumption() {
    LoadoutValuesDto values =
        shield(
            delay(8.0),
            resistance("PHYSICAL_MIN", 0.0),
            resistance("PHYSICAL_MAX", 0.45),
            resistance("ENERGY_MIN", 0.1),
            resistance("ENERGY_MAX", 0.1));

    assertThat(details.of(values, Locale.GERMAN).getFirst().lines())
        .containsExactly(
            new PartValueLine("Pause nach Ausfall", "8 s", List.of()),
            new PartValueLine(
                "Widerstand",
                "Physisch 0 % bis 45 % · Energie 10 %",
                List.of(ValueAssumption.SHIELD_DAMAGE_TYPES)));
  }

  @Test
  void aSignature_staysWithItsPart_andAPartWithoutAValueIsLeftOut() {
    LoadoutValuesDto none = noValues();
    LoadoutValuesDto values =
        new LoadoutValuesDto(
            none.damage(),
            none.defence(),
            none.resources(),
            new LoadoutTravelDto(
                List.of(),
                List.of(),
                List.of(
                    new LoadoutSignatureDto(
                        new SlotPartDto("rack", RACK), new SignatureValues(120.0, 0.0, null, null)),
                    new LoadoutSignatureDto(
                        new SlotPartDto("pdc", PDC),
                        new SignatureValues(null, null, null, null)))));

    assertThat(details.of(values, Locale.ENGLISH))
        .containsExactly(
            new PartValues(
                RACK.itemId() + "-1",
                "MSD-322 Rack",
                1,
                List.of(
                    new PartValueLine("EM signature", "120", List.of()),
                    new PartValueLine("IR signature", "0", List.of()))));
  }

  @Test
  void thePowerPools_stateTheirSize_orThatTheMountedPartsDecide() {
    ShipPowerPools pools =
        new ShipPowerPools(
            null,
            List.of(
                new PowerPool(0, "FIXED", "WeaponGun", 4, null),
                new PowerPool(1, "DYNAMIC", "Shield", null, 2),
                new PowerPool(2, "DYNAMIC", "SomethingNew", null, -1)));

    assertThat(details.powerPools(pools, Locale.GERMAN))
        .extracting(PartValueLine::label, PartValueLine::text)
        .containsExactly(
            tuple("Waffen", "4 Segmente"),
            tuple("Schilde", "Nach den verbauten Teilen, höchstens 2"),
            tuple("SomethingNew", "Nach den verbauten Teilen"));
    assertThat(details.powerPools(null, Locale.GERMAN)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SHIELD_MAX_REGEN",
        "SHIELD_DAMAGED_REGEN_DELAY",
        "SHIELD_ABSORPTION_STUN_MAX",
        "ARMOR_SIGNAL_INFRARED",
        "ARMOR_SIGNAL_ELECTROMAGNETIC",
        "ARMOR_SIGNAL_CROSS_SECTION",
        "VEHICLE_ARMOR_DAMAGE_MULTIPLIER_ENERGY",
        "VEHICLE_ARMOR_DAMAGE_TOTAL",
        "VEHICLE_ARMOR_PENETRATION_BASE_REDUCTION",
        "VEHICLE_ARMOR_PENETRATION_ABSORPTION_THERMAL",
        "VEHICLE_ARMOR_DEFLECTION_BIOCHEMICAL"
      })
  void everyStoredValueTheBackendLists_hasAName(String fact) {
    LoadoutValuesDto values = shield(new LoadoutFactDto(fact, "NONE", 1.0, null));

    assertThat(details.of(values, Locale.GERMAN)).hasSize(1);
    assertThat(details.of(values, Locale.ENGLISH)).hasSize(1);
  }

  private static LoadoutFactDto delay(double seconds) {
    return new LoadoutFactDto("SHIELD_DOWNED_REGEN_DELAY", "SECOND", seconds, null);
  }

  private static LoadoutFactDto resistance(String end, double value) {
    return new LoadoutFactDto(
        "SHIELD_RESISTANCE_" + end, "FRACTION", value, ValueAssumption.SHIELD_DAMAGE_TYPES);
  }

  private static LoadoutValuesDto shield(LoadoutFactDto... facts) {
    LoadoutValuesDto none = noValues();
    LoadoutShieldDto shield =
        new LoadoutShieldDto(new SlotPartDto("shield", RACK), null, List.of(facts));
    return new LoadoutValuesDto(
        none.damage(),
        new LoadoutDefenceDto(null, List.of(shield), List.of(), null),
        none.resources(),
        none.travel());
  }

  private static LoadoutValuesDto weapons(LoadoutWeaponDto... weapons) {
    LoadoutValuesDto none = noValues();
    return new LoadoutValuesDto(
        new LoadoutDamageDto(null, null, null, null, List.of(weapons), List.of()),
        none.defence(),
        none.resources(),
        none.travel());
  }

  private static LoadoutWeaponDto weapon(String slot) {
    return weapon(slot, new DamageByType(1_200.0, 0.0, null, null, null, null));
  }

  private static LoadoutWeaponDto weapon(String slot, DamageByType fallsOffFrom) {
    return new LoadoutWeaponDto(
        new SlotPartDto(slot, GUN),
        "RAPID",
        2,
        null,
        null,
        List.of(),
        null,
        750.0,
        RATE,
        2_400.0,
        null,
        null,
        null,
        new WeaponHeat(1.5, null, null, false),
        null,
        new WeaponFalloff(fallsOffFrom, null, null));
  }
}
