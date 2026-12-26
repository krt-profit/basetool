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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.inventory.client.InventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryAllocationDimension;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryAllocationWriteDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

/**
 * Unit tests for the three allocation proxy endpoints of {@link InventoryWriteController}
 * (REQ-INV-027): each calls the backend path with the right HTTP method and relays the backend
 * status and body verbatim.
 */
@ExtendWith(MockitoExtension.class)
class InventoryWriteControllerAllocationTest {

  @Mock private BackendApiClient backendApiClient;
  @Mock private InventoryInputPageController inputPageController;
  @Mock private InventoryListPageController listPageController;
  @Mock private LiveSyncLocalBus liveSyncLocalBus;

  private InventoryWriteController controller() {
    return new InventoryWriteController(
        new InventoryBackendClient(backendApiClient),
        inputPageController,
        listPageController,
        liveSyncLocalBus);
  }

  private static InventoryItemDto sentinel() {
    return new InventoryItemDto(
        UUID.randomUUID(),
        null,
        null,
        null,
        null,
        750,
        10.0,
        false,
        false,
        List.of(),
        0.0,
        List.of(),
        0.0,
        null,
        null,
        3L,
        null,
        null);
  }

  @Test
  void addAllocation_forwardsPostToBackendAndReturnsDto() {
    UUID id = UUID.randomUUID();
    InventoryAllocationWriteDto dto =
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 4.0, 1L, null);
    InventoryItemDto out = sentinel();
    when(backendApiClient.post(
            "/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id))
        .thenReturn(out);

    ResponseEntity<Object> result = controller().addAllocation(id, dto);

    assertEquals(200, result.getStatusCode().value());
    assertSame(out, result.getBody());
    verify(backendApiClient)
        .post("/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id);
  }

  @Test
  void addAllocation_onOverAllocation_propagates422() {
    UUID id = UUID.randomUUID();
    InventoryAllocationWriteDto dto =
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), 99.0, 1L, null);
    when(backendApiClient.post(
            "/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id))
        .thenThrow(
            new BackendServiceException(
                "over", null, 422, "OVER_ALLOCATION", "corr-422", List.of(), null));

    ResponseEntity<Object> result = controller().addAllocation(id, dto);

    assertEquals(422, result.getStatusCode().value());
  }

  @Test
  void changeAllocation_forwardsPatchToBackend() {
    UUID id = UUID.randomUUID();
    InventoryAllocationWriteDto dto =
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.MISSION, UUID.randomUUID(), 6.0, 2L, null);
    InventoryItemDto out = sentinel();
    when(backendApiClient.patch(
            "/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id))
        .thenReturn(out);

    ResponseEntity<Object> result = controller().changeAllocation(id, dto);

    assertEquals(200, result.getStatusCode().value());
    assertSame(out, result.getBody());
    verify(backendApiClient)
        .patch("/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id);
  }

  @Test
  void removeAllocation_forwardsBodyCarryingDeleteToBackend() {
    UUID id = UUID.randomUUID();
    InventoryAllocationWriteDto dto =
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.JOB_ORDER, UUID.randomUUID(), null, 3L, null);
    InventoryItemDto out = sentinel();
    when(backendApiClient.delete(
            eq("/api/v1/inventory/{id}/allocation"), eq(dto), eq(InventoryItemDto.class), eq(id)))
        .thenReturn(out);

    ResponseEntity<Object> result = controller().removeAllocation(id, dto);

    assertEquals(200, result.getStatusCode().value());
    assertSame(out, result.getBody());
    verify(backendApiClient)
        .delete("/api/v1/inventory/{id}/allocation", dto, InventoryItemDto.class, id);
  }
}
