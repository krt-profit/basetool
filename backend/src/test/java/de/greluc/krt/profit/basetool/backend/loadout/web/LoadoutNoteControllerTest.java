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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNotesDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Every note endpoint acts for the caller from the token (REQ-LOADOUT-009). */
@ExtendWith(MockitoExtension.class)
class LoadoutNoteControllerTest {

  private static final UUID CALLER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c1");
  private static final UUID LOADOUT = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c3");
  private static final UUID NOTE = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d1");
  private static final LoadoutNoteDto STORED = new LoadoutNoteDto(NOTE, "nose", "Text", 0, false);

  @Mock private LoadoutNoteService service;
  @InjectMocks private LoadoutNoteController controller;

  @Test
  void everyEndpoint_actsOnTheCallersLoadout() {
    LoadoutNotesDto notes = new LoadoutNotesDto(LOADOUT, List.of(STORED));
    LoadoutNoteCreateRequest create = new LoadoutNoteCreateRequest("nose", "Text");
    LoadoutNoteRequest change = new LoadoutNoteRequest("Neu", 0L);
    when(service.view(CALLER, LOADOUT)).thenReturn(notes);
    when(service.create(CALLER, LOADOUT, create)).thenReturn(STORED);
    when(service.change(CALLER, LOADOUT, NOTE, change)).thenReturn(STORED);

    assertThat(controller.listLoadoutNotes(LOADOUT, CALLER)).isSameAs(notes);
    assertThat(controller.createLoadoutNote(LOADOUT, create, CALLER)).isSameAs(STORED);
    assertThat(controller.changeLoadoutNote(LOADOUT, NOTE, change, CALLER)).isSameAs(STORED);
    controller.deleteLoadoutNote(LOADOUT, NOTE, 0L, CALLER);

    verify(service).delete(CALLER, LOADOUT, NOTE, 0L);
  }
}
