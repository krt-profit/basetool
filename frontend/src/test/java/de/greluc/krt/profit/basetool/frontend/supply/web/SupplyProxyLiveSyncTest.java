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

package de.greluc.krt.profit.basetool.frontend.supply.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import de.greluc.krt.profit.basetool.frontend.supply.client.SupplyBackendClient;
import de.greluc.krt.profit.basetool.frontend.supply.model.ReceiveDonationRequest;
import de.greluc.krt.profit.basetool.frontend.supply.model.RecordDonationRequest;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A donation that books goods in reaches the open Lager pages and starmaps (REQ-MAP-014). */
class SupplyProxyLiveSyncTest {

  private static final UUID ID = UUID.randomUUID();
  private static final ReceiveDonationRequest RECEIPT = new ReceiveDonationRequest(5.0, ID, 1L);

  private final SupplyBackendClient client = mock(SupplyBackendClient.class);
  private final LiveSyncLocalBus bus = mock(LiveSyncLocalBus.class);
  private final SupplyProxyController controller = new SupplyProxyController(client, bus);

  @Test
  void aReceivedPledgeIsAnnounced() {
    controller.receive(ID, RECEIPT);

    verify(bus).publishStockChanged();
  }

  @Test
  void aRecordedDonationIsAnnounced() {
    controller.record(new RecordDonationRequest(ID, null, ID, null, 500, 5.0, null, ID));

    verify(bus).publishStockChanged();
  }

  @Test
  void aRefusedReceiptAnnouncesNothing() {
    when(client.receive(ID, RECEIPT)).thenThrow(new BackendServiceException("refused", null, 409));

    assertThatThrownBy(() -> controller.receive(ID, RECEIPT))
        .isInstanceOf(BackendServiceException.class);
    verify(bus, never()).publishStockChanged();
  }
}
