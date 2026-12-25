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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.MISSILE;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.entry;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutRow;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RowValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The groups and rows of the slot table (REQ-LOADOUT-028, REQ-LOADOUT-031). */
class LoadoutTableTest {

  private final LoadoutTable table = new LoadoutTable(new SlotNames(messages()));

  @Test
  void aNestedSlot_isIndentedInTheGroupOfItsTopmostSlot() {
    List<LoadoutBand> bands =
        bands(
            slot("rack", null, LoadoutSlotKind.MISSILE_LAUNCHER, RACK),
            slot("rack/gun", "rack", LoadoutSlotKind.WEAPON_GUN, GUN),
            slot("nose", null, LoadoutSlotKind.WEAPON_GUN, GUN));

    assertThat(bands)
        .extracting(LoadoutBand::group)
        .containsExactly(LoadoutSlotGroup.WEAPONS, LoadoutSlotGroup.MISSILES);
    assertThat(bands.getLast().rows())
        .extracting(LoadoutRow::name, LoadoutRow::depth)
        .containsExactly(tuple("Raketenhalterung", 0), tuple("Waffenplatz", 1));
  }

  @Test
  void threeEqualNeighbours_formOneRowThatNamesTheirRange() {
    List<LoadoutRow> rows = missiles(3, -1);

    assertThat(rows).hasSize(2);
    assertThat(rows.get(1).name()).isEqualTo("Rakete 1–3");
    assertThat(rows.get(1).members())
        .extracting(LoadoutRow::name)
        .containsExactly("Rakete 1", "Rakete 2", "Rakete 3");
  }

  @Test
  void twoRunsOfOneKind_eachNameTheirFirstAndLastSlot() {
    List<ResolvedSlotDto> slots = new ArrayList<>();
    for (String port : List.of("left_1", "left_2", "right_1")) {
      slots.add(slot("wing_" + port, null, LoadoutSlotKind.WEAPON_GUN, GUN));
    }
    slots.add(slot("nose", null, LoadoutSlotKind.WEAPON_GUN, null));
    for (String port : List.of("top_1", "top_2", "bottom_1")) {
      slots.add(slot("side_" + port, null, LoadoutSlotKind.WEAPON_GUN, GUN));
    }

    assertThat(table.bands(slots, Map.of(), Locale.GERMAN).getFirst().rows())
        .extracting(LoadoutRow::name)
        .containsExactly(
            "Waffenplatz Flügel links 1 – Waffenplatz Flügel rechts",
            "Waffenplatz Nase",
            "Waffenplatz Seite oben 1 – Waffenplatz Seite unten");
  }

  @Test
  void twoEqualNeighbours_standAlone() {
    assertThat(missiles(2, -1)).allSatisfy(row -> assertThat(row.members()).isEmpty());
  }

  @Test
  void aSlotThatDiffers_standsAloneBetweenItsNeighbours() {
    assertThat(missiles(7, 3))
        .extracting(LoadoutRow::name)
        .containsExactly("Raketenhalterung", "Rakete 1–3", "Rakete 4", "Rakete 5–7");
  }

  @Test
  void aStaleEntry_standsAlone() {
    List<ResolvedSlotDto> slots = new ArrayList<>();
    for (int index = 0; index < 3; index++) {
      slots.add(
          slot(
              "missile_" + index,
              null,
              LoadoutSlotKind.MISSILE,
              MISSILE,
              PartOrigin.STAND_IN,
              entry(GUN, true)));
    }

    assertThat(table.bands(slots, Map.of(), Locale.GERMAN).getFirst().rows())
        .hasSize(3)
        .allMatch(LoadoutRow::stale);
  }

  @Test
  void aSlotWithSlotsBelow_isNeverPartOfARun() {
    List<ResolvedSlotDto> slots = new ArrayList<>();
    for (int index = 0; index < 3; index++) {
      String rack = "rack_" + index;
      slots.add(slot(rack, null, LoadoutSlotKind.MISSILE_LAUNCHER, RACK));
      slots.add(slot(rack + "/missile", rack, LoadoutSlotKind.MISSILE, MISSILE));
    }

    assertThat(table.bands(slots, Map.of(), Locale.GERMAN).getFirst().rows()).hasSize(6);
  }

  @Test
  void aRow_carriesTheValuesOfItsSlot() {
    RowValue alpha = new RowValue("loadout.value.alpha", "540", 540, false);

    assertThat(
            table
                .bands(
                    List.of(slot("nose", null, LoadoutSlotKind.WEAPON_GUN, GUN)),
                    Map.of("nose", List.of(alpha)),
                    Locale.GERMAN)
                .getFirst()
                .rows()
                .getFirst()
                .values())
        .containsExactly(alpha);
  }

  private List<LoadoutBand> bands(ResolvedSlotDto... slots) {
    return table.bands(List.of(slots), Map.of(), Locale.GERMAN);
  }

  private List<LoadoutRow> missiles(int count, int different) {
    List<ResolvedSlotDto> slots = new ArrayList<>();
    slots.add(slot("rack", null, LoadoutSlotKind.MISSILE_LAUNCHER, RACK));
    for (int index = 0; index < count; index++) {
      slots.add(
          slot(
              "rack/missile_" + index,
              "rack",
              LoadoutSlotKind.MISSILE,
              index == different ? null : MISSILE));
    }
    return table.bands(slots, Map.of(), Locale.GERMAN).getFirst().rows();
  }
}
