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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.entry;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which slots ask how the member got their part (REQ-LOADOUT-007). */
class ProvenancePanelsTest {

  @Test
  void aSlotWithAnOutdatedPart_orWithoutOne_asksForNothing() {
    LoadoutPreviewDto resolved =
        new LoadoutPreviewDto(
            SHIP,
            SHIP,
            false,
            null,
            List.of(
                chosen("nose", false),
                chosen("tail", true),
                slot("empty", null, LoadoutSlotKind.WEAPON_GUN, null)),
            List.of(),
            List.of());

    assertThat(ProvenancePanels.of(resolved)).containsOnlyKeys("nose");
  }

  private static ResolvedSlotDto chosen(String path, boolean stale) {
    return slot(
        path,
        null,
        named(LoadoutSlotKind.WEAPON_GUN, null),
        GUN,
        PartOrigin.ENTRY,
        entry(GUN, stale));
  }
}
