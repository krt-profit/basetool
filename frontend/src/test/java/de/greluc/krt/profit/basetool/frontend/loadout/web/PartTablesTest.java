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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidateDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartTable;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The table of the part dialog (REQ-LOADOUT-028). */
class PartTablesTest {

  private final PartTables tables = new PartTables(new RowValues(new Quantities(messages())));

  @Test
  void aColumnStandsForEveryValueAPartStates_inAFixedOrder() {
    PartTable table =
        tables.of(
            List.of(
                new LoadoutCandidateDto(GUN, true, LoadoutFitVerdict.FITS, true, values("nose")),
                new LoadoutCandidateDto(
                    RACK, false, LoadoutFitVerdict.UNVERIFIED, null, noValues())),
            Locale.GERMAN);

    assertThat(table.columns())
        .containsExactly(
            "loadout.value.alpha", "loadout.value.dps", "loadout.value.part.powerDrawn");
    assertThat(table.rows())
        .extracting(PartTable.Row::name)
        .containsExactly("Attrition-3 Repeater", "MSD-322 Rack");
    assertThat(table.rows()).extracting(PartTable.Row::unverified).containsExactly(false, true);
  }

  @Test
  void aCell_carriesTheShownTextTheAmountToSortByAndTheEstimate() {
    PartTable.Row row =
        tables
            .of(
                List.of(
                    new LoadoutCandidateDto(
                        GUN, true, LoadoutFitVerdict.FITS, null, values("nose"))),
                Locale.GERMAN)
            .rows()
            .getFirst();

    assertThat(row.value("loadout.value.alpha"))
        .isEqualTo(new RowValue("loadout.value.alpha", "540", 540.4, false));
    assertThat(row.value("loadout.value.dps"))
        .extracting(RowValue::amount, RowValue::estimated)
        .containsExactly(1234.5, true);
    assertThat(row.value("loadout.value.missiles")).isNull();
  }
}
