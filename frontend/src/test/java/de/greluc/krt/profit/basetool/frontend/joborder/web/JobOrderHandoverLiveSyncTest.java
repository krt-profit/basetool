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

package de.greluc.krt.profit.basetool.frontend.joborder.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.joborder.client.JobOrderBackendClient;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderHandoverForm;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderHandoverForm.JobOrderHandoverItemForm;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderItemHandoverForm;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderItemHandoverForm.JobOrderItemHandoverEntryForm;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import de.greluc.krt.profit.basetool.frontend.kernel.web.MutationResponseHelper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/** A handover books out of the Lager, which open Lager pages and starmaps hear of (REQ-MAP-014). */
class JobOrderHandoverLiveSyncTest {

  private static final UUID ORDER = UUID.randomUUID();

  private final JobOrderBackendClient client = mock(JobOrderBackendClient.class);
  private final LiveSyncLocalBus bus = mock(LiveSyncLocalBus.class);
  private final JobOrderWriteController controller =
      new JobOrderWriteController(
          client, mock(MutationResponseHelper.class), bus, mock(JobOrderCreation.class));

  private final JobOrderHandoverForm materials = new JobOrderHandoverForm();
  private final JobOrderItemHandoverForm items = new JobOrderItemHandoverForm();

  /** The four ways a handover reaches the backend. */
  private enum Handover {
    MATERIALS,
    MATERIALS_IN_PLACE,
    ITEMS,
    ITEMS_IN_PLACE
  }

  @BeforeEach
  void setUp() {
    JobOrderHandoverItemForm material = new JobOrderHandoverItemForm();
    material.setInventoryItemId(UUID.randomUUID());
    material.setAmount(2.0);
    materials.setItems(List.of(material));
    JobOrderItemHandoverEntryForm item = new JobOrderItemHandoverEntryForm();
    item.setJobOrderItemId(UUID.randomUUID());
    item.setAmount(1);
    items.setEntries(List.of(item));
  }

  @ParameterizedTest
  @EnumSource(Handover.class)
  void aHandoverAnnouncesTheLager(Handover handover) {
    book(handover);

    verify(bus).publishStockChanged();
  }

  @ParameterizedTest
  @EnumSource(Handover.class)
  void aRefusedHandoverAnnouncesNothing(Handover handover) {
    BackendServiceException refused = new BackendServiceException("refused", null, 422);
    when(client.createHandover(any(), any())).thenThrow(refused);
    when(client.createItemHandover(any(), any())).thenThrow(refused);

    book(handover);

    verify(bus, never()).publishStockChanged();
  }

  private void book(Handover handover) {
    switch (handover) {
      case MATERIALS ->
          controller.createHandover(ORDER, materials, new RedirectAttributesModelMap());
      case MATERIALS_IN_PLACE -> controller.createHandoverAjax(ORDER, materials);
      case ITEMS -> controller.createItemHandover(ORDER, items, new RedirectAttributesModelMap());
      case ITEMS_IN_PLACE -> controller.createItemHandoverAjax(ORDER, items);
    }
  }
}
