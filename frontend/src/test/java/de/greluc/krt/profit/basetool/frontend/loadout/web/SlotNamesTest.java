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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotName;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import java.util.Arrays;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The names of slots, derived from kind and port name (REQ-LOADOUT-030). */
class SlotNamesTest {

  private final SlotNames names = new SlotNames(messages());

  @Test
  void aName_isTheKindsWordWithThePositionWords_andTheNumberTheBackendGives() {
    ResolvedSlotDto gun =
        slot(
            "gun",
            null,
            named(LoadoutSlotKind.WEAPON_GUN, 2, SlotPosition.WING, SlotPosition.LEFT),
            null);

    assertThat(name(gun, Locale.GERMAN)).isEqualTo("Waffenplatz Flügel links 2");
    assertThat(name(gun, Locale.ENGLISH)).isEqualTo("Weapon mount wing left 2");
  }

  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void everyKindAndEveryPosition_hasAWordOfItsOwn(String language) {
    Locale locale = Locale.of(language);

    assertThat(Arrays.stream(SlotPosition.values()).map(position -> positionWord(position, locale)))
        .doesNotContain("")
        .doesNotHaveDuplicates();
    assertThat(Arrays.stream(LoadoutSlotKind.values()).map(kind -> names.kind(kind, locale)))
        .doesNotContain("")
        .doesNotHaveDuplicates();
  }

  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void aTopAndAnUpperTurretUnderOneParent_haveDifferentNames(String language) {
    Locale locale = Locale.of(language);

    assertThat(name(turret("turret_top", LoadoutSlotKind.TURRET, SlotPosition.TOP, null), locale))
        .isNotEqualTo(
            name(turret("turret_upper", LoadoutSlotKind.TURRET, SlotPosition.UPPER, null), locale));
  }

  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void aMountAndACrewedTurretAtOnePlace_haveDifferentNames(String language) {
    Locale locale = Locale.of(language);
    for (LoadoutPartDto part : Arrays.asList(null, PDC)) {
      assertThat(name(turret("remote_1", LoadoutSlotKind.TURRET, SlotPosition.TOP, part), locale))
          .isNotEqualTo(
              name(
                  turret("remote_2", LoadoutSlotKind.TURRET_BASE, SlotPosition.TOP, part), locale));
    }
  }

  @Test
  void aTorpedoBay_aRemoteTurretAndPointDefence_haveWordsOfTheirOwn() {
    assertThat(name(slot("bay/hardpointTorpedo", null, LoadoutSlotKind.MISSILE_LAUNCHER, null)))
        .isEqualTo("Torpedoschacht");
    assertThat(name(turret("remote_turret", LoadoutSlotKind.TURRET, SlotPosition.TOP, null)))
        .isEqualTo("Ferngesteuerter Turm Oberseite");
    assertThat(name(turret("defence", LoadoutSlotKind.TURRET, SlotPosition.REAR, PDC)))
        .isEqualTo("Punktverteidigung hinten");
    assertThat(name(slot("remote/gun_mount", null, LoadoutSlotKind.TURRET, null)))
        .isEqualTo("Geschützhalterung");
  }

  @ParameterizedTest
  @EnumSource(LoadoutSlotKind.class)
  void aSlotWithoutAPosition_isNamedByItsKindInBothLanguages(LoadoutSlotKind kind) {
    ResolvedSlotDto slot = slot("hardpoint_x1", null, kind, null);

    assertThat(name(slot, Locale.GERMAN)).isEqualTo(names.kind(kind, Locale.GERMAN));
    assertThat(name(slot, Locale.ENGLISH)).isEqualTo(names.kind(kind, Locale.ENGLISH));
  }

  private String positionWord(SlotPosition position, Locale locale) {
    SlotName gun = named(LoadoutSlotKind.WEAPON_GUN, null, position);
    return name(slot("gun", null, gun, null), locale)
        .substring(names.kind(LoadoutSlotKind.WEAPON_GUN, locale).length())
        .strip();
  }

  private static ResolvedSlotDto turret(
      String path, LoadoutSlotKind kind, SlotPosition position, @Nullable LoadoutPartDto part) {
    return slot(path, null, named(kind, null, position), part);
  }

  private String name(ResolvedSlotDto slot) {
    return name(slot, Locale.GERMAN);
  }

  private String name(ResolvedSlotDto slot, Locale locale) {
    return names.of(slot, locale).text();
  }
}
