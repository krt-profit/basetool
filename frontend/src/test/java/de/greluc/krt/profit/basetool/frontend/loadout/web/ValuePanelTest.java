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

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueLine;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What the values panel and the rows say of the calculator's answer (REQ-LCALC-001, -004). */
class ValuePanelTest {

  private final Quantities quantities = new Quantities(messages());

  @Test
  void aSum_isWrittenInThePagesLanguage_andStatesWhatItRestsOn() {
    List<ValueGroup> groups =
        new ValuePanel(quantities, messages()).groups(values("nose"), Locale.GERMAN);

    assertThat(groups).extracting(ValueGroup::key).containsExactly("damage", "defence", "power");
    ValueLine dps = groups.getFirst().lines().get(1);
    assertThat(dps.text()).isEqualTo("1.234");
    assertThat(dps.estimated()).isTrue();
    assertThat(groups.getFirst().assumptions()).containsExactly(ValueAssumption.SEQUENCE_STEP_RATE);
  }

  @Test
  void anIncompleteSum_namesThePartsWithoutAValue() {
    ValueLine drawn =
        new ValuePanel(quantities, messages())
            .groups(values("nose"), Locale.ENGLISH)
            .getLast()
            .lines()
            .getFirst();

    assertThat(drawn.text()).isEqualTo("12 segments");
    assertThat(drawn.missing()).containsExactly("MSD-322 Rack");
  }

  @Test
  void anUnknownValue_isListedWithoutANumber() {
    ValueLine hull =
        new ValuePanel(quantities, messages())
            .groups(values("nose"), Locale.GERMAN)
            .get(1)
            .lines()
            .getFirst();

    assertThat(hull.labelKey()).isEqualTo("loadout.value.hullHealth");
    assertThat(hull.text()).isNull();
  }

  @Test
  void aWeaponsRow_showsAlphaAndDps_andMarksAnAssumedRate() {
    assertThat(new RowValues(quantities).bySlot(values("nose"), Locale.GERMAN).get("nose"))
        .containsExactly(
            new RowValue("loadout.value.alpha", "540", 540.4, false),
            new RowValue("loadout.value.dps", "1.234", 1234.5, true));
  }

  @Test
  void withoutAnAnswer_noRowHasAValue() {
    assertThat(new RowValues(quantities).bySlot(null, Locale.GERMAN)).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(ValueAssumption.class)
  void everyAssumption_hasASentenceInBothLanguages(ValueAssumption assumption) {
    String key = "loadout.assumption." + assumption.name();

    assertThat(messages().getMessage(key, null, Locale.GERMAN)).endsWith(".");
    assertThat(messages().getMessage(key, null, Locale.ENGLISH))
        .endsWith(".")
        .isNotEqualTo(messages().getMessage(key, null, Locale.GERMAN));
  }
}
