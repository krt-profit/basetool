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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Swaps and moves act on the caller's loadout (REQ-LOADOUT-006, REQ-LOADOUT-018). */
@ExtendWith(MockitoExtension.class)
class LoadoutSlotControllerTest {

  private static final UUID CALLER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c1");
  private static final UUID LOADOUT = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c3");

  @Mock private LoadoutSwapService swaps;
  @Mock private LoadoutCommands commands;
  @InjectMocks private LoadoutSlotController controller;

  @Test
  void bothEndpoints_actOnTheCallersLoadout() {
    LoadoutSwapRequest swap =
        new LoadoutSwapRequest(List.of(), new SlotEntryRequest("nose", null, null, null, null));
    LoadoutSwapDto plan = new LoadoutSwapDto(List.of(), List.of());
    LoadoutMoveRequest move = new LoadoutMoveRequest(0L, "nose", "tail", false);
    LoadoutMoveDto moved =
        new LoadoutMoveDto(
            new LoadoutEquipmentDto(LOADOUT, LOADOUT, 1L, null, null, List.of(), List.of()),
            List.of(),
            new LoadoutNotesDto(LOADOUT, List.of()));
    when(swaps.plan(CALLER, LOADOUT, swap)).thenReturn(plan);
    when(commands.moveEntry(CALLER, LOADOUT, move, NotesAccess.GRANTED)).thenReturn(moved);

    assertThat(controller.planLoadoutSwap(LOADOUT, swap, CALLER)).isSameAs(plan);
    assertThat(controller.moveLoadoutEntry(LOADOUT, move, CALLER)).isSameAs(moved);
  }
}
