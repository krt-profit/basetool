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

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.PDC;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The names of slots, derived from kind and port name (REQ-LOADOUT-030). */
class SlotNamesTest {

  private final SlotNames names = new SlotNames(messages());

  @Test
  void aName_isTheKindsWordWithThePositionWordsOfThePort() {
    ResolvedSlotDto gun =
        slot("hardpoint_weapon_wing_left", null, LoadoutSlotKind.WEAPON_GUN, null);

    assertThat(names(Locale.GERMAN, gun)).containsExactly("Waffenplatz Flügel links");
    assertThat(names(Locale.ENGLISH, gun)).containsExactly("Weapon mount wing left");
  }

  @Test
  void onlyTheOwnPortNamesTheSlot_andCamelCaseSplitsWords() {
    assertThat(
            names(
                Locale.ENGLISH,
                slot("turret_left/hardpointUpperGun", null, LoadoutSlotKind.WEAPON_GUN, null)))
        .containsExactly("Weapon mount upper");
  }

  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void equalNamesUnderOneParent_areNumbered_andNoTwoAreTheSame(String language) {
    List<String> shown =
        names(
            Locale.of(language),
            slot("rack_left", null, LoadoutSlotKind.MISSILE_LAUNCHER, null),
            slot("rack_left/missile_01", "rack_left", LoadoutSlotKind.MISSILE, null),
            slot("rack_left/missile_02", "rack_left", LoadoutSlotKind.MISSILE, null),
            slot("rack_top", null, LoadoutSlotKind.MISSILE_LAUNCHER, null),
            slot("rack_upper", null, LoadoutSlotKind.MISSILE_LAUNCHER, null),
            slot("rack_top/missile_01", "rack_top", LoadoutSlotKind.MISSILE, null));

    assertThat(List.of(shown.get(0), shown.get(3), shown.get(4))).doesNotHaveDuplicates();
    assertThat(shown.get(1)).endsWith(" 1");
    assertThat(shown.get(2)).endsWith(" 2");
    assertThat(shown.get(5)).doesNotEndWith(" 1");
  }

  @Test
  void aTorpedoBay_aRemoteTurretAndPointDefence_haveWordsOfTheirOwn() {
    assertThat(
            names(
                Locale.GERMAN,
                slot("hardpoint_torpedo_bay", null, LoadoutSlotKind.MISSILE_LAUNCHER, null),
                slot("hardpoint_remote_turret_top", null, LoadoutSlotKind.TURRET_BASE, null),
                slot("hardpoint_defence_rear", null, LoadoutSlotKind.TURRET, PDC)))
        .containsExactly("Torpedoschacht", "Ferngesteuerter Turm oben", "Punktverteidigung hinten");
  }

  @ParameterizedTest
  @EnumSource(LoadoutSlotKind.class)
  void aPortWithoutAKnownWord_isNamedByItsKindInBothLanguages(LoadoutSlotKind kind) {
    ResolvedSlotDto slot = slot("hardpoint_x1", null, kind, null);

    assertThat(names(Locale.GERMAN, slot)).containsExactly(names.kind(kind, Locale.GERMAN));
    assertThat(names(Locale.ENGLISH, slot)).containsExactly(names.kind(kind, Locale.ENGLISH));
  }

  private List<String> names(Locale locale, ResolvedSlotDto... slots) {
    return names.of(Arrays.asList(slots), locale).stream().map(SlotNames.SlotName::text).toList();
  }
}
