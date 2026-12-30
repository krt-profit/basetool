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

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.frontend.catalogue.web.CatalogueCorrectionMarkers;
import de.greluc.krt.profit.basetool.frontend.identity.web.HomeLocationPreferenceReader;
import de.greluc.krt.profit.basetool.frontend.inventory.client.InventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.inventory.model.AggregatedInventoryDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.CheckoutType;
import de.greluc.krt.profit.basetool.frontend.inventory.model.GroupedInventoryDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryForm;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemBookOutDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemNoteUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemPersonalRebookDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryStackDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.ItemAttributeFilter;
import de.greluc.krt.profit.basetool.frontend.inventory.model.LagerQuery;
import de.greluc.krt.profit.basetool.frontend.joborder.model.UpdateDeliveredRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncLocalBus;
import de.greluc.krt.profit.basetool.frontend.kernel.model.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.MaterialReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ItemPickerLabels;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class InventoryPageControllerTest {

  /**
   * Shared real {@link ParallelPageLoader} for the input-page tests. The loader runs each catalog
   * supplier on a virtual thread against the mocked {@link BackendApiClient}; a single static
   * instance avoids spinning up a fresh virtual-thread executor per test method.
   */
  private static final ParallelPageLoader PARALLEL = new ParallelPageLoader();

  private static final String MATERIAL_DRILLDOWN =
      "/api/v1/inventory/material/{id}?page={page}&size={size}";

  private static final String GAME_ITEM_DRILLDOWN =
      "/api/v1/inventory/game-item/{id}?page={page}&size={size}";

  private BackendApiClient backendApiClient;
  private InventoryPageController controller;
  private InventoryListPageController listController;
  private InventoryInputPageController inputController;
  private InventoryWriteController writeController;

  @BeforeEach
  void setUp() {
    backendApiClient = mock(BackendApiClient.class);
    InventoryBackendClient inventoryClient = new InventoryBackendClient(backendApiClient);
    InventoryCatalogs catalogs = new InventoryCatalogs(inventoryClient);
    controller =
        new InventoryPageController(
            inventoryClient,
            catalogs,
            mock(ItemPickerLabels.class),
            mock(CatalogueCorrectionMarkers.class));
    listController = new InventoryListPageController(inventoryClient, catalogs);
    inputController =
        new InventoryInputPageController(
            inventoryClient, PARALLEL, catalogs, mock(HomeLocationPreferenceReader.class));
    writeController =
        new InventoryWriteController(
            inventoryClient, inputController, listController, mock(LiveSyncLocalBus.class));
  }

  @Test
  void viewAggregatedInventory_shouldReturnIndexPage() {
    Model model = new ConcurrentModel();
    PageResponse<AggregatedInventoryDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewAggregatedInventory(null, null, null, null, model);

    assertEquals("inventory/inventory-index", view);
    assertTrue(model.containsAttribute("aggregated"));
    assertTrue(model.containsAttribute("materials"));
  }

  @Test
  void viewAggregatedInventory_shouldHandleException() {
    Model model = new ConcurrentModel();
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenThrow(new RuntimeException("Backend error"));

    String view = controller.viewAggregatedInventory(null, null, null, null, model);

    assertEquals("inventory/inventory-index", view);
    assertEquals("error.inventory.aggregate.load", model.getAttribute("error"));
  }

  @Test
  void viewAggregatedInventory_fragmentResults_returnsResultsFragmentSelector() {
    Model model = new ConcurrentModel();
    PageResponse<AggregatedInventoryDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewAggregatedInventory(null, null, null, "results", model);

    assertEquals("inventory/inventory-index :: inventoryResults", view);
  }

  @Test
  void viewMaterialInventory_shouldReturnMaterialPage() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewMaterialInventory(materialId, null, null, null, model);

    assertEquals("inventory/inventory-material", view);
    assertTrue(model.containsAttribute("items"));
    assertSame(page, model.getAttribute("inventoryMaterialPage"));
    assertEquals(List.of(50, 100, 200), model.getAttribute("pageSizes"));
    assertEquals(materialId, model.getAttribute("selectedMaterialId"));
  }

  /**
   * The material drilldown names its material for the page head from the catalog when the current
   * page holds no row to read it from.
   */
  @Test
  void viewMaterialInventory_namesTheMaterialFromTheCatalogWhenThePageIsEmpty() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);
    when(backendApiClient.getCached(any(), anyTypeRef()))
        .thenReturn(
            List.of(
                new MaterialReferenceDto(UUID.randomUUID(), "Laranite", "SCU"),
                new MaterialReferenceDto(materialId, "Quantanium", "SCU")));

    controller.viewMaterialInventory(materialId, null, null, null, model);

    assertEquals("Quantanium", model.getAttribute("materialName"));
  }

  @Test
  void viewMaterialInventory_forwardsPageAndWhitelistedSizeToBackend() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 3, 100, 350, 4, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    controller.viewMaterialInventory(materialId, 3, 100, null, model);

    verify(backendApiClient)
        .get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(3), eq(100));
  }

  @Test
  void viewMaterialInventory_snapsOutOfListSizeBackToDefault() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    controller.viewMaterialInventory(materialId, -1, 1000, null, model);

    verify(backendApiClient)
        .get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(0), eq(50));
  }

  @Test
  void viewMaterialInventory_withFragmentResults_returnsFragmentWithoutCatalogFetch() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 1, 50, 120, 3, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewMaterialInventory(materialId, 1, null, "results", model);

    assertEquals("inventory/inventory-material :: inventoryMaterialResults", view);
    verify(backendApiClient, never()).getCached(any(), anyTypeRef());
    verify(backendApiClient, times(1)).get(anyString(), anyTypeRef(), any(Object[].class));
  }

  @Test
  void viewGameItemInventory_shouldReturnItemPageAndForwardPaging() {
    Model model = new ConcurrentModel();
    UUID gameItemId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 2, 100, 250, 3, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewGameItemInventory(gameItemId, 2, 100, null, model);

    assertEquals("inventory/inventory-game-item", view);
    assertTrue(model.containsAttribute("items"));
    assertSame(page, model.getAttribute("inventoryGameItemPage"));
    assertEquals(List.of(50, 100, 200), model.getAttribute("pageSizes"));
    assertEquals(gameItemId, model.getAttribute("selectedGameItemId"));
    verify(backendApiClient)
        .get(eq(GAME_ITEM_DRILLDOWN), anyTypeRef(), eq(gameItemId), eq(2), eq(100));
  }

  @Test
  void viewGameItemInventory_snapsOutOfListSizeAndReturnsResultsFragment() {
    Model model = new ConcurrentModel();
    UUID gameItemId = UUID.randomUUID();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(page);

    String view = controller.viewGameItemInventory(gameItemId, null, 1000, "results", model);

    assertEquals("inventory/inventory-game-item :: inventoryGameItemResults", view);
    verify(backendApiClient)
        .get(eq(GAME_ITEM_DRILLDOWN), anyTypeRef(), eq(gameItemId), eq(0), eq(50));
  }

  @Test
  void viewMaterialInventory_clampsOutOfRangePageToLastPage() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> overrun =
        new PageResponse<>(List.of(), 5, 50, 40, 1, Collections.emptyList());
    PageResponse<InventoryItemDto> lastPage =
        new PageResponse<>(List.of(), 0, 50, 40, 1, Collections.emptyList());
    when(backendApiClient.get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(5), eq(50)))
        .thenReturn(overrun);
    when(backendApiClient.get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(0), eq(50)))
        .thenReturn(lastPage);

    controller.viewMaterialInventory(materialId, 5, null, null, model);

    assertSame(lastPage, model.getAttribute("inventoryMaterialPage"));
    verify(backendApiClient)
        .get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(5), eq(50));
    verify(backendApiClient)
        .get(eq(MATERIAL_DRILLDOWN), anyTypeRef(), eq(materialId), eq(0), eq(50));
  }

  @Test
  void viewMaterialInventory_doesNotClampAGenuinelyEmptyMaterial() {
    Model model = new ConcurrentModel();
    UUID materialId = UUID.randomUUID();
    PageResponse<InventoryItemDto> empty =
        new PageResponse<>(List.of(), 0, 50, 0, 0, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(empty);

    controller.viewMaterialInventory(materialId, 0, null, null, model);

    verify(backendApiClient, times(1)).get(anyString(), anyTypeRef(), any(Object[].class));
  }

  @Test
  void viewGameItemInventory_clampsOverrunPageAndResolvesTitleFromLastPage() {
    Model model = new ConcurrentModel();
    UUID gameItemId = UUID.randomUUID();
    PageResponse<InventoryItemDto> overrun =
        new PageResponse<>(List.of(), 3, 50, 20, 1, Collections.emptyList());
    InventoryItemDto row =
        new InventoryItemDto(
            UUID.randomUUID(),
            null,
            null,
            new InventoryGameItemReferenceDto(gameItemId, "Quantum Drive", "RSI", "VEHICLE_ITEM"),
            null,
            null,
            4.0,
            false,
            false,
            List.of(),
            null,
            List.of(),
            null,
            null,
            null,
            1L,
            null,
            null);
    PageResponse<InventoryItemDto> lastPage =
        new PageResponse<>(List.of(row), 0, 50, 20, 1, Collections.emptyList());
    when(backendApiClient.get(eq(GAME_ITEM_DRILLDOWN), anyTypeRef(), eq(gameItemId), eq(3), eq(50)))
        .thenReturn(overrun);
    when(backendApiClient.get(eq(GAME_ITEM_DRILLDOWN), anyTypeRef(), eq(gameItemId), eq(0), eq(50)))
        .thenReturn(lastPage);

    controller.viewGameItemInventory(gameItemId, 3, null, null, model);

    assertSame(lastPage, model.getAttribute("inventoryGameItemPage"));
    assertEquals("Quantum Drive", model.getAttribute("gameItemName"));
  }

  @Test
  void viewMyInventory_shouldReturnMyInventoryPage() {
    Model model = new ConcurrentModel();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(page);

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null, null, null, null, null, null, null, false, false, false, false, null, null,
                null, null, null),
            false,
            model);

    assertEquals("inventory/inventory-my", view);
    assertTrue(model.containsAttribute("items"));
    assertTrue(model.containsAttribute("inventoryForm"));
  }

  @Test
  void viewMyInventory_shouldForwardMaterialAndMinQualityFiltersToBackend() {
    Model model = new ConcurrentModel();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(page);
    UUID materialId = UUID.randomUUID();
    UUID jobOrderId = UUID.randomUUID();

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null,
                List.of(materialId),
                500,
                List.of(jobOrderId),
                null,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null),
            false,
            model);

    assertEquals("inventory/inventory-my", view);
    assertEquals(List.of(materialId), model.getAttribute("selectedMaterialIds"));
    assertEquals(500, model.getAttribute("selectedMinQuality"));
    assertEquals(List.of(jobOrderId), model.getAttribute("selectedJobOrderIds"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    String groupedUrl =
        urlCaptor.getAllValues().stream()
            .filter(u -> u.contains("/api/v1/inventory/my-inventory/grouped"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Personal grouped endpoint was not called"));
    assertTrue(groupedUrl.contains("materialIds=" + materialId), "materialIds must be forwarded");
    assertTrue(groupedUrl.contains("minQuality=500"), "minQuality must be forwarded");
    assertTrue(
        groupedUrl.contains("jobOrderIds=" + jobOrderId),
        "jobOrderIds must be forwarded alongside new filters");
  }

  @Test
  void viewMyInventory_personalOnly_forwardsFlagToBackendAndModel() {
    Model model = new ConcurrentModel();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null, null, null, null, null, null, null, true, false, false, false, null, null,
                null, null, null),
            false,
            model);

    assertEquals("inventory/inventory-my", view);
    assertEquals(true, model.getAttribute("selectedPersonalOnly"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    String groupedUrl =
        urlCaptor.getAllValues().stream()
            .filter(u -> u.contains("/api/v1/inventory/my-inventory/grouped"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Personal grouped endpoint was not called"));
    assertTrue(
        groupedUrl.contains("personalOnly=true"), "personalOnly must be forwarded to the backend");
  }

  @Test
  void viewMyInventory_nonPersonalOnly_forwardsFlagToBackendAndModel() {
    Model model = new ConcurrentModel();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null, null, null, null, null, null, null, false, true, false, false, null, null,
                null, null, null),
            false,
            model);

    assertEquals("inventory/inventory-my", view);
    assertEquals(true, model.getAttribute("selectedNonPersonalOnly"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    String groupedUrl =
        urlCaptor.getAllValues().stream()
            .filter(u -> u.contains("/api/v1/inventory/my-inventory/grouped"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Personal grouped endpoint was not called"));
    assertTrue(
        groupedUrl.contains("nonPersonalOnly=true"),
        "nonPersonalOnly must be forwarded to the backend");
  }

  @Test
  void viewMyInventory_shouldReturnFragmentWhenRequested() {
    Model model = new ConcurrentModel();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(page);

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null, null, null, null, null, null, null, false, false, false, false, null, null,
                null, null, null),
            true,
            model);

    assertEquals("inventory/inventory-my :: inventoryTableFragment", view);
  }

  @Test
  void myEntryIds_material_forwardsFiltersAndReturnsIds() {
    UUID materialId = UUID.randomUUID();
    UUID jobOrderId = UUID.randomUUID();
    UUID entryA = UUID.randomUUID();
    UUID entryB = UUID.randomUUID();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of(entryA, entryB));

    List<UUID> ids =
        listController.myEntryIds(
            new LagerQuery(
                null,
                List.of(materialId),
                500,
                List.of(jobOrderId),
                null,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null));

    assertEquals(List.of(entryA, entryB), ids);
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient).get(urlCaptor.capture(), anyTypeRef());
    String url = urlCaptor.getValue();
    assertTrue(
        url.contains("/api/v1/inventory/my-inventory/entry-ids"),
        "the select-all proxy must hit the backend entry-ids endpoint");
    assertTrue(url.contains("materialIds=" + materialId), "materialIds must be forwarded");
    assertTrue(url.contains("minQuality=500"), "minQuality must be forwarded");
    assertTrue(url.contains("jobOrderIds=" + jobOrderId), "jobOrderIds must be forwarded");
    assertFalse(url.contains("catalog=ITEM"), "the material view must not relay catalog=ITEM");
  }

  @Test
  void myEntryIds_itemsView_relaysCatalogItemAndGameItemFilters() {
    UUID gameItemId = UUID.randomUUID();
    UUID entry = UUID.randomUUID();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of(entry));

    List<UUID> ids =
        listController.myEntryIds(
            new LagerQuery(
                "items",
                null,
                null,
                null,
                null,
                List.of(gameItemId),
                null,
                true,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null));

    assertEquals(List.of(entry), ids);
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient).get(urlCaptor.capture(), anyTypeRef());
    String url = urlCaptor.getValue();
    assertTrue(url.contains("catalog=ITEM"), "the items view must relay catalog=ITEM");
    assertTrue(url.contains("gameItemIds=" + gameItemId), "gameItemIds must be forwarded");
    assertTrue(url.contains("personalOnly=true"), "personalOnly must be forwarded");
  }

  @Test
  void myEntryIds_nullBackendResult_returnsEmptyList() {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);

    assertEquals(
        List.of(),
        listController.myEntryIds(
            new LagerQuery(
                null, null, null, null, null, null, null, false, false, false, false, null, null,
                null, null, null)));
  }

  @Test
  void viewAllInventory_shouldReturnAllInventoryPage() {
    Model model = new ConcurrentModel();
    PageResponse<InventoryItemDto> page =
        new PageResponse<>(List.of(), 0, 1, 0, 1, Collections.emptyList());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(page);

    String view =
        listController.viewAllInventory(
            new LagerQuery(
                null,
                List.of(UUID.randomUUID()),
                100,
                null,
                null,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null),
            false,
            model);

    assertEquals("inventory/inventory-admin", view);
    assertTrue(model.containsAttribute("items"));
  }

  @Test
  void viewInputPage_shouldReturnInputPage() {
    Model model = new ConcurrentModel();
    String view = inputController.viewInputPage(null, model);
    assertEquals("inventory/inventory-input", view);
  }

  @Test
  void addInventoryItem_shouldRedirectOnSuccess() {
    InventoryForm form = new InventoryForm();
    InventoryForm.Entry entry = form.getEntries().getFirst();
    entry.setMaterialId(UUID.randomUUID());
    entry.setLocationId(UUID.randomUUID());
    entry.setQuality(100);
    entry.setAmount(50.0);

    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(false);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    InventoryItemDto expectedDto =
        new InventoryItemDto(
            UUID.randomUUID(),
            null,
            null,
            null,
            null,
            10,
            100.0,
            false,
            false,
            java.util.List.of(),
            null,
            java.util.List.of(),
            null,
            null,
            null,
            1L,
            null,
            null);
    when(backendApiClient.post(anyString(), any(), eq(InventoryItemDto.class)))
        .thenReturn(expectedDto);

    String view =
        writeController.addInventoryItem(
            form, bindingResult, new ConcurrentModel(), redirectAttributes);

    assertEquals("redirect:/inventory", view);
    assertTrue(redirectAttributes.getFlashAttributes().containsKey("successToast"));
  }

  @Test
  void addInventoryItem_shouldHandleValidationError() {
    InventoryForm form = new InventoryForm();
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(true);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    String view =
        writeController.addInventoryItem(
            form, bindingResult, new ConcurrentModel(), redirectAttributes);

    assertEquals("inventory/inventory-input", view);
  }

  @Test
  void addInventoryItem_shouldHandleBackendException() {
    InventoryForm form = new InventoryForm();
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(false);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    when(backendApiClient.post(anyString(), any(), eq(InventoryItemDto.class)))
        .thenThrow(new RuntimeException("Error"));

    String view =
        writeController.addInventoryItem(
            form, bindingResult, new ConcurrentModel(), redirectAttributes);

    assertEquals("redirect:/inventory/input", view);
    assertTrue(redirectAttributes.getFlashAttributes().containsKey("errorToast"));
  }

  @Test
  void bookOutInventoryItem_shouldRedirectOnSuccess() {
    UUID id = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm form =
        new de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm();
    form.setAmount(10.0);
    form.setVersion(1L);
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(false);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    when(backendApiClient.post(anyString(), any(), eq(Void.class), any(Object[].class)))
        .thenReturn(null);

    String view =
        writeController.bookOutInventoryItem(
            id,
            form,
            bindingResult,
            new ConcurrentModel(),
            redirectAttributes,
            "/inventory?storage=all");

    assertEquals("redirect:/inventory?storage=all", view);
    assertTrue(redirectAttributes.getFlashAttributes().containsKey("successToast"));
  }

  @Test
  void bookOutInventoryItem_shouldHandleBackendException() {
    UUID id = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm form =
        new de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm();
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(false);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    when(backendApiClient.post(anyString(), any(), eq(Void.class), any(Object[].class)))
        .thenThrow(new RuntimeException("Update error"));

    String view =
        writeController.bookOutInventoryItem(
            id,
            form,
            bindingResult,
            new ConcurrentModel(),
            redirectAttributes,
            "/inventory?storage=all");

    assertEquals("redirect:/inventory?storage=all", view);
    assertTrue(redirectAttributes.getFlashAttributes().containsKey("errorToast"));
  }

  @Test
  void bookOutInventoryItem_shouldPreserveFiltersFromRefererOnSuccess() {
    UUID id = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm form =
        new de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm();
    form.setAmount(5.0);
    form.setVersion(1L);
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(false);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    when(backendApiClient.post(anyString(), any(), eq(Void.class), any(Object[].class)))
        .thenReturn(null);

    String referer =
        "https://example.org/inventory?storage=my&materialIds=11111111-1111-1111-1111-111111111111&minQuality=50&jobOrderIds=22222222-2222-2222-2222-222222222222&fragment=true";
    String view =
        writeController.bookOutInventoryItem(
            id, form, bindingResult, new ConcurrentModel(), redirectAttributes, referer);

    assertEquals(
        "redirect:/inventory?storage=my&materialIds=11111111-1111-1111-1111-111111111111&minQuality=50&jobOrderIds=22222222-2222-2222-2222-222222222222",
        view);
    assertTrue(redirectAttributes.getFlashAttributes().containsKey("successToast"));
  }

  @Test
  void bookOutInventoryItem_shouldPreserveFiltersForAdminView() {
    UUID id = UUID.randomUUID();
    de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm form =
        new de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryBookOutForm();
    form.setAmount(5.0);
    form.setVersion(1L);
    BindingResult bindingResult = mock(BindingResult.class);
    when(bindingResult.hasErrors()).thenReturn(true);
    RedirectAttributes redirectAttributes = new RedirectAttributesModelMap();

    String referer =
        "https://example.org/inventory?storage=all&missionIds=33333333-3333-3333-3333-333333333333&page=2";
    ConcurrentModel renderModel = new ConcurrentModel();
    String view =
        writeController.bookOutInventoryItem(
            id, form, bindingResult, renderModel, redirectAttributes, referer);

    assertEquals("inventory/inventory-admin", view);
    assertEquals("error.validation.failed", renderModel.getAttribute("errorToast"));
    assertEquals(id, renderModel.getAttribute("showBookOutModal"));
  }

  @Test
  void buildInventoryRedirectFromReferer_shouldHandleNullAndEmptyReferer() {
    assertEquals(
        "/inventory?storage=my",
        InventoryWriteController.buildInventoryRedirectFromReferer("/inventory?storage=my", null));
    assertEquals(
        "/inventory?storage=my",
        InventoryWriteController.buildInventoryRedirectFromReferer("/inventory?storage=my", ""));
    assertEquals(
        "/inventory?storage=my",
        InventoryWriteController.buildInventoryRedirectFromReferer(
            "/inventory?storage=my", "https://example.org/inventory?storage=my"));
    assertEquals(
        "/inventory?storage=all",
        InventoryWriteController.buildInventoryRedirectFromReferer(
            "/inventory?storage=all", "https://example.org/inventory?storage=all&fragment=true"));
  }

  @Test
  void updateInventoryItemNote_shouldReturnOkWithUpdatedDtoOnSuccess() {
    UUID id = UUID.randomUUID();
    InventoryItemNoteUpdateRequest request = new InventoryItemNoteUpdateRequest("hello", 1L);
    InventoryItemDto updated =
        new InventoryItemDto(
            id,
            null,
            null,
            null,
            null,
            100,
            10.0,
            false,
            false,
            java.util.List.of(),
            null,
            java.util.List.of(),
            null,
            "hello",
            null,
            2L,
            null,
            null);
    when(backendApiClient.put(
            eq("/api/v1/inventory/{id}/note"), eq(request), eq(InventoryItemDto.class), eq(id)))
        .thenReturn(updated);

    org.springframework.http.ResponseEntity<?> response =
        writeController.updateInventoryItemNote(id, request);

    assertEquals(200, response.getStatusCode().value());
    assertSame(updated, response.getBody());
  }

  @ParameterizedTest
  @ValueSource(strings = {"OPTIMISTIC_LOCK", "PESSIMISTIC_LOCK"})
  void updateInventoryItemNote_backendConflict_isRelayedAsItIs(String code) {
    UUID id = UUID.randomUUID();
    InventoryItemNoteUpdateRequest request = new InventoryItemNoteUpdateRequest("hello", 1L);
    de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException ex =
        new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
            "refused", null, 409, code, null, java.util.List.of(), "backend detail");
    when(backendApiClient.put(anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(ex);

    org.springframework.http.ResponseEntity<?> response =
        writeController.updateInventoryItemNote(id, request);

    assertEquals(409, response.getStatusCode().value());
    java.util.Map<?, ?> body =
        org.junit.jupiter.api.Assertions.assertInstanceOf(java.util.Map.class, response.getBody());
    assertEquals(code, body.get("code"));
    assertEquals("backend detail", body.get("detail"));
  }

  @Test
  void updateInventoryItemNote_shouldPropagate403FromBackendServiceException() {
    UUID id = UUID.randomUUID();
    InventoryItemNoteUpdateRequest request = new InventoryItemNoteUpdateRequest("hello", 1L);
    de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException ex =
        new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
            "Backend service returned error: 403 FORBIDDEN", null, 403);
    when(backendApiClient.put(anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(ex);

    org.springframework.http.ResponseEntity<?> response =
        writeController.updateInventoryItemNote(id, request);

    assertEquals(403, response.getStatusCode().value());
  }

  @Test
  void updateInventoryItemNote_leavesAGenericExceptionToTheGlobalHandler() {
    UUID id = UUID.randomUUID();
    InventoryItemNoteUpdateRequest request = new InventoryItemNoteUpdateRequest("hello", 1L);
    when(backendApiClient.put(anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(new RuntimeException("boom"));

    assertThrows(
        RuntimeException.class, () -> writeController.updateInventoryItemNote(id, request));
  }

  @Test
  void updateDelivered_letsALostSessionReachTheGlobalHandler() {
    UUID id = UUID.randomUUID();
    when(backendApiClient.patch(
            anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(
            new de.greluc.krt.profit.basetool.frontend.kernel.backend
                .ReauthenticationRequiredException("token gone", null));

    assertThrows(
        de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException
            .class,
        () ->
            writeController.updateDelivered(
                id, new UpdateDeliveredRequest(true, UUID.randomUUID(), 1L)));
  }

  @Test
  void transferInventoryItem_fullyConsumed_returns204() {
    UUID id = UUID.randomUUID();
    InventoryItemBookOutDto dto =
        new InventoryItemBookOutDto(
            10.0,
            UUID.randomUUID(),
            null,
            CheckoutType.TRANSFER,
            null,
            null,
            1L,
            null,
            null,
            null,
            null);
    when(backendApiClient.post(
            eq("/api/v1/inventory/{id}/book-out"), eq(dto), eq(InventoryItemDto.class), eq(id)))
        .thenReturn(null);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.transferInventoryItem(id, dto);

    assertEquals(204, response.getStatusCode().value());
    assertNull(response.getBody());
  }

  @Test
  void transferInventoryItem_notFullyConsumed_returns200WithBody() {
    UUID id = UUID.randomUUID();
    InventoryItemBookOutDto dto =
        new InventoryItemBookOutDto(
            5.0,
            UUID.randomUUID(),
            null,
            CheckoutType.TRANSFER,
            null,
            null,
            1L,
            null,
            null,
            null,
            null);
    InventoryItemDto remaining =
        new InventoryItemDto(
            id,
            null,
            null,
            null,
            null,
            100,
            45.0,
            false,
            false,
            java.util.List.of(),
            null,
            java.util.List.of(),
            null,
            null,
            null,
            2L,
            null,
            null);
    when(backendApiClient.post(
            eq("/api/v1/inventory/{id}/book-out"), eq(dto), eq(InventoryItemDto.class), eq(id)))
        .thenReturn(remaining);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.transferInventoryItem(id, dto);

    assertEquals(200, response.getStatusCode().value());
    assertSame(remaining, response.getBody());
  }

  @Test
  void transferInventoryItem_conflict_propagatesProblemJsonWithCode() {
    UUID id = UUID.randomUUID();
    InventoryItemBookOutDto dto =
        new InventoryItemBookOutDto(
            10.0,
            UUID.randomUUID(),
            null,
            CheckoutType.TRANSFER,
            null,
            null,
            1L,
            null,
            null,
            null,
            null);
    de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException ex =
        new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
            "Backend returned 409 [OPTIMISTIC_LOCK]",
            null,
            409,
            "OPTIMISTIC_LOCK",
            null,
            java.util.List.of(),
            null);
    when(backendApiClient.post(anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(ex);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.transferInventoryItem(id, dto);

    assertEquals(409, response.getStatusCode().value());
    assertEquals(
        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON,
        response.getHeaders().getContentType());
    java.util.Map<?, ?> body = (java.util.Map<?, ?>) response.getBody();
    assertNotNull(body);
    assertEquals("OPTIMISTIC_LOCK", body.get("code"));
  }

  @Test
  void updateDelivered_success_returnsUpdatedDtoWithBumpedVersion() {
    UUID id = UUID.randomUUID();
    UpdateDeliveredRequest request = new UpdateDeliveredRequest(true, UUID.randomUUID(), 1L);
    InventoryItemDto updated =
        new InventoryItemDto(
            id,
            null,
            null,
            null,
            null,
            100,
            10.0,
            false,
            false,
            java.util.List.of(),
            null,
            java.util.List.of(),
            null,
            null,
            null,
            2L,
            null,
            null);
    when(backendApiClient.patch(
            eq("/api/v1/inventory/{id}/delivered"),
            eq(request),
            eq(InventoryItemDto.class),
            eq(id)))
        .thenReturn(updated);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.updateDelivered(id, request);

    assertEquals(200, response.getStatusCode().value());
    assertSame(updated, response.getBody());
    assertEquals(Long.valueOf(2L), ((InventoryItemDto) response.getBody()).version());
  }

  @Test
  void updateDelivered_conflict_propagatesProblemJsonWithCode() {
    UUID id = UUID.randomUUID();
    UpdateDeliveredRequest request = new UpdateDeliveredRequest(true, UUID.randomUUID(), 1L);
    de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException ex =
        new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
            "Backend returned 409 [OPTIMISTIC_LOCK]",
            null,
            409,
            "OPTIMISTIC_LOCK",
            null,
            java.util.List.of(),
            null);
    when(backendApiClient.patch(
            anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(ex);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.updateDelivered(id, request);

    assertEquals(409, response.getStatusCode().value());
    assertEquals(
        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON,
        response.getHeaders().getContentType());
    java.util.Map<?, ?> body = (java.util.Map<?, ?>) response.getBody();
    assertNotNull(body);
    assertEquals("OPTIMISTIC_LOCK", body.get("code"));
  }

  @Test
  void rebookPersonalInventoryItem_success_returnsNewRow() {
    UUID id = UUID.randomUUID();
    InventoryItemPersonalRebookDto dto = new InventoryItemPersonalRebookDto(5.0, 1L, null, null);
    InventoryItemDto newRow =
        new InventoryItemDto(
            UUID.randomUUID(),
            null,
            null,
            null,
            null,
            100,
            5.0,
            true,
            false,
            java.util.List.of(),
            null,
            java.util.List.of(),
            null,
            null,
            null,
            1L,
            null,
            null);
    when(backendApiClient.post(
            eq("/api/v1/inventory/{id}/personal-rebook"),
            eq(dto),
            eq(InventoryItemDto.class),
            eq(id)))
        .thenReturn(newRow);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.rebookPersonalInventoryItem(id, dto);

    assertEquals(200, response.getStatusCode().value());
    assertSame(newRow, response.getBody());
    verify(backendApiClient)
        .post(
            eq("/api/v1/inventory/{id}/personal-rebook"),
            eq(dto),
            eq(InventoryItemDto.class),
            eq(id));
  }

  @Test
  void rebookPersonalInventoryItem_conflict_propagatesProblemJson() {
    UUID id = UUID.randomUUID();
    InventoryItemPersonalRebookDto dto = new InventoryItemPersonalRebookDto(5.0, 1L, null, null);
    de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException ex =
        new de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException(
            "Backend returned 409 [OPTIMISTIC_LOCK]",
            null,
            409,
            "OPTIMISTIC_LOCK",
            null,
            java.util.List.of(),
            null);
    when(backendApiClient.post(anyString(), any(), eq(InventoryItemDto.class), any(Object[].class)))
        .thenThrow(ex);

    org.springframework.http.ResponseEntity<Object> response =
        writeController.rebookPersonalInventoryItem(id, dto);

    assertEquals(409, response.getStatusCode().value());
    assertEquals(
        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON,
        response.getHeaders().getContentType());
    java.util.Map<?, ?> body = (java.util.Map<?, ?>) response.getBody();
    assertNotNull(body);
    assertEquals("OPTIMISTIC_LOCK", body.get("code"));
  }

  /**
   * REQ-INV-040: the location filter reaches the backend on the material view of "Mein Lager", is
   * echoed into the model for the checked state, and its options are derived from the grouped
   * result's stacks rather than from a location catalog lookup.
   */
  @Test
  void viewMyInventory_locationFilter_forwardedToBackendAndOptionsComeFromTheStacks() {
    Model model = new ConcurrentModel();
    UUID locationId = UUID.randomUUID();
    LocationReferenceDto location = new LocationReferenceDto(locationId, "Everus Harbor");
    InventoryStackDto stack =
        new InventoryStackDto(null, location, 700, false, false, null, 10.0, 700.0, 700, 1, false);
    GroupedInventoryDto group =
        new GroupedInventoryDto(null, null, 10.0, 700.0, 700, List.of(stack));
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of(group));

    String view =
        listController.viewMyInventory(
            new LagerQuery(
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(locationId),
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null),
            false,
            model);

    assertEquals("inventory/inventory-my", view);
    assertEquals(List.of(locationId), model.getAttribute("selectedLocationIds"));
    assertEquals(List.of(location), model.getAttribute("locations"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    String groupedUrl =
        urlCaptor.getAllValues().stream()
            .filter(u -> u.contains("/api/v1/inventory/my-inventory/grouped"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Personal grouped endpoint was not called"));
    assertTrue(groupedUrl.contains("locationIds=" + locationId), "locationIds must be forwarded");
  }

  /**
   * REQ-INV-040: the options must survive an active location filter. Deriving them from the
   * filtered result would leave the dropdown holding only the locations already picked, so the user
   * could never widen the selection again — the controller therefore re-reads the view unfiltered
   * and the option list keeps the location that the filter excluded.
   */
  @Test
  void viewMyInventory_locationOptions_areNotNarrowedByTheActiveLocationFilter() {
    Model model = new ConcurrentModel();
    UUID pickedId = UUID.randomUUID();
    LocationReferenceDto picked = new LocationReferenceDto(pickedId, "Everus Harbor");
    LocationReferenceDto other = new LocationReferenceDto(UUID.randomUUID(), "Area18");
    GroupedInventoryDto filtered =
        new GroupedInventoryDto(
            null,
            null,
            10.0,
            700.0,
            700,
            List.of(
                new InventoryStackDto(
                    null, picked, 700, false, false, null, 10.0, 700.0, 700, 1, false)));
    GroupedInventoryDto unfiltered =
        new GroupedInventoryDto(
            null,
            null,
            30.0,
            700.0,
            700,
            List.of(
                new InventoryStackDto(
                    null, picked, 700, false, false, null, 10.0, 700.0, 700, 1, false),
                new InventoryStackDto(
                    null, other, 700, false, false, null, 20.0, 700.0, 700, 1, false)));
    when(backendApiClient.get(anyString(), anyTypeRef()))
        .thenAnswer(invocation -> {
          String url = invocation.getArgument(0);
          if (url.contains("/api/v1/inventory/my-inventory/grouped")) {
            return url.contains("locationIds=") ? List.of(filtered) : List.of(unfiltered);
          }
          return List.of();
        });

    listController.viewMyInventory(
        new LagerQuery(
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(pickedId),
            false,
            false,
            false,
            false,
            null,
            null,
            null,
            null,
            null),
        false,
        model);

    assertEquals(List.of(other, picked), model.getAttribute("locations"));
  }

  /**
   * REQ-INV-063: the item-attribute filters reach the backend, are echoed into the model, and their
   * options come from the unfiltered stock so an active filter never narrows its own options.
   */
  @Test
  void viewMyInventory_itemAttributeFilters_forwardedAndOptionsComeFromUnfilteredStock() {
    Model model = new ConcurrentModel();
    InventoryGameItemReferenceDto drive =
        new InventoryGameItemReferenceDto(
            UUID.randomUUID(), "FR-66", null, "VEHICLE_ITEM", "QUANTUM_DRIVE", 2, "A", "MILITARY");
    InventoryGameItemReferenceDto shield =
        new InventoryGameItemReferenceDto(
            UUID.randomUUID(), "Rampart", null, "VEHICLE_ITEM", "SHIELD", 1, "C", "CIVILIAN");
    InventoryGameItemReferenceDto rifle =
        new InventoryGameItemReferenceDto(UUID.randomUUID(), "P4-AR", null, "WEAPON");
    GroupedInventoryDto driveGroup =
        new GroupedInventoryDto(null, drive, 1.0, null, null, List.of());
    GroupedInventoryDto shieldGroup =
        new GroupedInventoryDto(null, shield, 1.0, null, null, List.of());
    GroupedInventoryDto rifleGroup =
        new GroupedInventoryDto(null, rifle, 1.0, null, null, List.of());
    when(backendApiClient.get(anyString(), anyTypeRef()))
        .thenAnswer(invocation -> {
          String url = invocation.getArgument(0);
          if (url.contains("/api/v1/inventory/my-inventory/grouped")) {
            return url.contains("itemClasses=")
                ? List.of(driveGroup)
                : List.of(driveGroup, shieldGroup, rifleGroup);
          }
          return List.of();
        });

    listController.viewMyInventory(
        new LagerQuery(
            "items",
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            false,
            null,
            List.of("QUANTUM_DRIVE"),
            List.of(2),
            null,
            List.of("MILITARY")),
        false,
        model);

    assertEquals(List.of(driveGroup), model.getAttribute("groupedItems"));
    assertEquals(
        new ItemAttributeOptions(
            List.of("VEHICLE_ITEM", "WEAPON"),
            List.of("QUANTUM_DRIVE", "SHIELD"),
            List.of(1, 2),
            List.of("A", "C"),
            List.of("CIVILIAN", "MILITARY")),
        model.getAttribute("itemAttributeOptions"));
    assertEquals(List.of(drive, shield, rifle), model.getAttribute("gameItems"));
    assertEquals(
        new ItemAttributeFilter(
            null, List.of("QUANTUM_DRIVE"), List.of(2), null, List.of("MILITARY")),
        model.getAttribute("selectedItemAttributes"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    assertTrue(
        urlCaptor.getAllValues().stream()
            .anyMatch(u ->
                u.contains("/api/v1/inventory/my-inventory/grouped")
                    && u.contains("componentTypes=QUANTUM_DRIVE")
                    && u.contains("sizes=2")
                    && u.contains("itemClasses=MILITARY")),
        "the attribute filters must be forwarded");
  }

  /** REQ-INV-063: "Alle markieren" selects with the same attribute filters as the table. */
  @Test
  void myEntryIds_itemAttributeFilters_forwarded() {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());

    listController.myEntryIds(
        new LagerQuery(
            "items",
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            false,
            List.of("WEAPON"),
            null,
            null,
            List.of("B"),
            List.of("STEALTH")));

    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient).get(urlCaptor.capture(), anyTypeRef());
    assertTrue(urlCaptor.getValue().contains("kinds=WEAPON"));
    assertTrue(urlCaptor.getValue().contains("grades=B"));
    assertTrue(urlCaptor.getValue().contains("itemClasses=STEALTH"));
  }

  /** REQ-INV-040: the shared "Einheitslager" relays the same filter. */
  @Test
  void viewAllInventory_locationFilter_forwardedToBackendAndModel() {
    Model model = new ConcurrentModel();
    UUID locationId = UUID.randomUUID();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());

    String view =
        listController.viewAllInventory(
            new LagerQuery(
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(locationId),
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null),
            false,
            model);

    assertEquals("inventory/inventory-admin", view);
    assertEquals(List.of(locationId), model.getAttribute("selectedLocationIds"));
    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.atLeastOnce())
        .get(urlCaptor.capture(), anyTypeRef());
    String groupedUrl =
        urlCaptor.getAllValues().stream()
            .filter(u -> u.contains("/api/v1/inventory/all/grouped"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Global grouped endpoint was not called"));
    assertTrue(groupedUrl.contains("locationIds=" + locationId), "locationIds must be forwarded");
  }

  /**
   * REQ-INV-040 + REQ-INV-034: "Alle markieren" resolves the same set the filtered table shows, so
   * the select-all proxy relays the location filter on both views. Without this the bulk selection
   * would reach past the location the user is looking at.
   */
  @Test
  void myEntryIds_locationFilter_forwardedOnBothViews() {
    UUID locationId = UUID.randomUUID();
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());

    listController.myEntryIds(
        new LagerQuery(
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(locationId),
            false,
            false,
            false,
            false,
            null,
            null,
            null,
            null,
            null));
    listController.myEntryIds(
        new LagerQuery(
            "items",
            null,
            null,
            null,
            null,
            null,
            List.of(locationId),
            false,
            false,
            false,
            false,
            null,
            null,
            null,
            null,
            null));

    org.mockito.ArgumentCaptor<String> urlCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.Mockito.verify(backendApiClient, org.mockito.Mockito.times(2))
        .get(urlCaptor.capture(), anyTypeRef());
    assertTrue(
        urlCaptor.getAllValues().stream()
            .allMatch(u ->
                u.contains("/api/v1/inventory/my-inventory/entry-ids")
                    && u.contains("locationIds=" + locationId)),
        "both views must relay locationIds to the select-all endpoint");
  }
}
