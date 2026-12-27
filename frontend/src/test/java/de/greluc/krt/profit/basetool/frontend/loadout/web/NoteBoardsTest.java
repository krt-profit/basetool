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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.NoteBoard;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which slot a private note stands on (REQ-LOADOUT-009). */
class NoteBoardsTest {

  @Test
  void aNoteTheBackendCallsWithoutSlot_standsOnNone_evenWhenThePageShowsItsSlot() {
    LoadoutNoteDto placed = note("nose", false);
    LoadoutNoteDto left = note("tail", true);
    LoadoutNoteDto unknown = note("gone", false);

    NoteBoard board =
        NoteBoards.of(
            new LoadoutNotesDto(LoadoutPageFixtures.LOADOUT, List.of(placed, left, unknown)),
            List.of(
                LoadoutPageFixtures.slot(
                    "nose", null, LoadoutSlotKind.WEAPON_GUN, LoadoutPageFixtures.GUN),
                LoadoutPageFixtures.slot(
                    "tail", null, LoadoutSlotKind.WEAPON_GUN, LoadoutPageFixtures.GUN)));

    assertThat(board.bySlot()).containsOnlyKeys("nose").containsValue(placed);
    assertThat(board.withoutSlot()).containsExactly(left, unknown);
  }

  private static LoadoutNoteDto note(String slot, boolean withoutSlot) {
    return new LoadoutNoteDto(UUID.randomUUID(), slot, "Test note", 0L, withoutSlot);
  }
}
