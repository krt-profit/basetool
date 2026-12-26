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

package de.greluc.krt.profit.basetool.frontend.inventory.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.inventory.client.InventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryForm;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/** A book-in reaches the open Lager pages and starmaps (REQ-FE-015, REQ-MAP-014). */
class InventoryBookInLiveSyncTest {

  private final InventoryBackendClient client = mock(InventoryBackendClient.class);
  private final LiveSyncLocalBus bus = mock(LiveSyncLocalBus.class);
  private final InventoryWriteController controller =
      new InventoryWriteController(
          client,
          mock(InventoryInputPageController.class),
          mock(InventoryListPageController.class),
          bus);

  @Test
  void aBookInIsAnnounced() {
    bookIn();

    verify(bus).publishStockChanged();
  }

  @Test
  void aRefusedBookInAnnouncesNothing() {
    when(client.create(any())).thenThrow(new BackendServiceException("refused", null, 422));

    bookIn();

    verify(bus, never()).publishStockChanged();
  }

  private void bookIn() {
    InventoryForm form = new InventoryForm();
    InventoryForm.Entry entry = form.getEntries().getFirst();
    entry.setMaterialId(UUID.randomUUID());
    entry.setLocationId(UUID.randomUUID());
    entry.setQuality(100);
    entry.setAmount(5.0);
    controller.addInventoryItem(
        form,
        new BeanPropertyBindingResult(form, "inventoryForm"),
        new ConcurrentModel(),
        new RedirectAttributesModelMap());
  }
}
