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

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopied;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutEquipmentService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSharingDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutViewDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutViewService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ShipLoadoutsDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Every loadout endpoint acts for the caller from the token (REQ-LOADOUT-001). */
@ExtendWith(MockitoExtension.class)
class LoadoutControllerTest {

  private static final UUID CALLER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c1");
  private static final UUID SHIP = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c2");
  private static final UUID LOADOUT = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c3");
  private static final LoadoutDto STORED =
      new LoadoutDto(LOADOUT, "Escort", null, 1L, Instant.EPOCH);

  private static final ActiveLoadoutDto ACTIVE = new ActiveLoadoutDto(LOADOUT, Instant.EPOCH, 1L);

  @Mock private LoadoutService service;
  @Mock private LoadoutCommands commands;
  @Mock private LoadoutEquipmentService equipment;
  @Mock private LoadoutViewService views;

  private LoadoutController controller;

  @BeforeEach
  void setUp() {
    controller = new LoadoutController(commands, service, equipment, views);
  }

  @Test
  void readAndCreate_actOnTheCallersShip() {
    ShipLoadoutsDto view =
        new ShipLoadoutsDto(
            SHIP,
            "Ada",
            "Gladius",
            true,
            ACTIVE,
            List.of(STORED),
            List.of(STORED.id()),
            new LoadoutSharingDto(false, List.of()),
            List.of());
    LoadoutCreateRequest request = new LoadoutCreateRequest("Escort", null);
    when(service.view(CALLER, SHIP)).thenReturn(view);
    when(commands.create(CALLER, SHIP, request)).thenReturn(STORED);

    assertThat(controller.listShipLoadouts(SHIP, CALLER)).isSameAs(view);
    assertThat(controller.createLoadout(SHIP, request, CALLER)).isSameAs(STORED);
  }

  @Test
  void theActiveMark_isChangedOnTheCallersShip() {
    ActiveLoadoutRequest request = new ActiveLoadoutRequest(LOADOUT, 0L);
    when(commands.changeActive(CALLER, SHIP, request)).thenReturn(ACTIVE);

    assertThat(controller.changeActiveLoadout(SHIP, request, CALLER)).isSameAs(ACTIVE);
  }

  @Test
  void theEquipment_isReadAndSavedOnTheCallersLoadout() {
    LoadoutEquipmentDto stored =
        new LoadoutEquipmentDto(LOADOUT, SHIP, 1L, null, null, List.of(), List.of());
    LoadoutEquipmentRequest request = new LoadoutEquipmentRequest(0L, List.of(), null, List.of());
    when(equipment.view(CALLER, LOADOUT)).thenReturn(stored);
    when(commands.saveEquipment(CALLER, LOADOUT, request)).thenReturn(stored);

    assertThat(controller.readLoadoutEquipment(LOADOUT, CALLER)).isSameAs(stored);
    assertThat(controller.changeLoadoutEquipment(LOADOUT, request, CALLER)).isSameAs(stored);
  }

  @Test
  void theResolvedLoadout_isReadForTheCaller() {
    LoadoutViewDto view =
        new LoadoutViewDto(LOADOUT, SHIP, SHIP, 0L, null, false, null, List.of(), List.of());
    when(views.view(CALLER, LOADOUT)).thenReturn(view);

    assertThat(controller.readResolvedLoadout(LOADOUT, CALLER)).isSameAs(view);
  }

  @Test
  void copyLabelAndDelete_actOnTheCallersLoadout() {
    LoadoutCopyRequest copy = new LoadoutCopyRequest("Escort 2");
    LoadoutLabelRequest label = new LoadoutLabelRequest("Racing", null, 0L);
    when(commands.copy(CALLER, LOADOUT, copy, NotesAccess.GRANTED))
        .thenReturn(new LoadoutCopied(STORED, 0));
    when(commands.changeLabel(CALLER, LOADOUT, label)).thenReturn(STORED);

    assertThat(controller.copyLoadout(LOADOUT, copy, CALLER)).isSameAs(STORED);
    assertThat(controller.changeLoadoutLabel(LOADOUT, label, CALLER)).isSameAs(STORED);
    controller.deleteLoadout(LOADOUT, CALLER);

    verify(commands).delete(CALLER, LOADOUT);
  }

  @Test
  void aPreview_isForTheCallersShip() {
    LoadoutPreviewRequest request = new LoadoutPreviewRequest(List.of(), null, List.of());
    LoadoutPreviewDto answer =
        new LoadoutPreviewDto(SHIP, SHIP, false, null, List.of(), List.of(), List.of());
    when(views.preview(CALLER, SHIP, request)).thenReturn(answer);

    assertThat(controller.previewLoadout(SHIP, request, CALLER)).isSameAs(answer);
  }
}
