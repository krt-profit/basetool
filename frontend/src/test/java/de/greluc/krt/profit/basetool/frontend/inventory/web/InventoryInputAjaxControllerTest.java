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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryAllocationInput;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryForm;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemBatchCreateDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemCreateDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * MVC tests for the AJAX book-in endpoint {@link InventoryWriteController#addInventoryItemAjax}:
 * success returns the listing URL, a personal entry with an order or mission is rejected with
 * {@code 422} without a backend call, several entries go to the batch create without allocations
 * (REQ-INV-073), backend failures are relayed as {@code problem+json} with the refused entry, and a
 * header-less POST reaches the redirect handler.
 */
@SpringBootTest
class InventoryInputAjaxControllerTest {

  private static final UUID MATERIAL_ID = UUID.randomUUID();
  private static final UUID LOCATION_ID = UUID.randomUUID();

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_valid_postsToBackendAndReturnsSourceTargetUrl() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.targetUrl").value("/inventory?storage=my"));

    verify(backendApiClient).post(eq("/api/v1/inventory"), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_itemMode_sendsGameItemIdWithNullQuality() throws Exception {
    UUID gameItemId = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].gameItemId", gameItemId.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.targetUrl").value("/inventory?storage=my"));

    InventoryItemCreateDto request = captureCreateRequest();
    org.assertj.core.api.Assertions.assertThat(request.gameItemId()).isEqualTo(gameItemId);
    org.assertj.core.api.Assertions.assertThat(request.materialId()).isNull();
    org.assertj.core.api.Assertions.assertThat(request.quality()).isNull();
    org.assertj.core.api.Assertions.assertThat(request.missionId()).isNull();
    org.assertj.core.api.Assertions.assertThat(request.mergeStock()).isFalse();
    org.assertj.core.api.Assertions.assertThat(request.missionAllocations()).isEmpty();
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_singleAllocationWithoutAmount_earmarksFullEntryAmount()
      throws Exception {
    UUID missionId = UUID.randomUUID();
    UUID jobOrderId = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("missionAllocations[0].targetId", missionId.toString())
                .param("missionAllocations[0].amount", "")
                .param("jobOrderAllocations[0].targetId", jobOrderId.toString())
                .param("jobOrderAllocations[0].amount", "")
                .param("source", "my"))
        .andExpect(status().isOk());

    InventoryItemCreateDto request = captureCreateRequest();
    org.assertj.core.api.Assertions.assertThat(request.missionAllocations())
        .containsExactly(new InventoryAllocationInput(missionId, 23d, null));
    org.assertj.core.api.Assertions.assertThat(request.jobOrderAllocations())
        .containsExactly(new InventoryAllocationInput(jobOrderId, 23d, null));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_multipleAllocations_refusesBlankAmountRow() throws Exception {
    UUID firstMission = UUID.randomUUID();
    UUID secondMission = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("missionAllocations[0].targetId", firstMission.toString())
                .param("missionAllocations[0].amount", "5")
                .param("missionAllocations[1].targetId", secondMission.toString())
                .param("missionAllocations[1].amount", "")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_ALLOCATION_AMOUNT_MISSING"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_multipleOrders_refusesBlankAmountRow() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("jobOrderAllocations[0].targetId", UUID.randomUUID().toString())
                .param("jobOrderAllocations[0].amount", "")
                .param("jobOrderAllocations[1].targetId", UUID.randomUUID().toString())
                .param("jobOrderAllocations[1].amount", "")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_ALLOCATION_AMOUNT_MISSING"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_multipleAllocationsWithEveryAmount_sendsEachSlice() throws Exception {
    UUID firstMission = UUID.randomUUID();
    UUID secondMission = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("missionAllocations[0].targetId", firstMission.toString())
                .param("missionAllocations[0].amount", "5")
                .param("missionAllocations[1].targetId", secondMission.toString())
                .param("missionAllocations[1].amount", "8")
                .param("missionAllocations[2].targetId", "")
                .param("missionAllocations[2].amount", "")
                .param("source", "my"))
        .andExpect(status().isOk());

    org.assertj.core.api.Assertions.assertThat(captureCreateRequest().missionAllocations())
        .containsExactly(
            new InventoryAllocationInput(firstMission, 5d, null),
            new InventoryAllocationInput(secondMission, 8d, null));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_singleAllocationWithAmount_keepsExplicitAmount() throws Exception {
    UUID missionId = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("missionAllocations[0].targetId", missionId.toString())
                .param("missionAllocations[0].amount", "7.5")
                .param("missionAllocations[1].targetId", "")
                .param("missionAllocations[1].amount", "")
                .param("source", "my"))
        .andExpect(status().isOk());

    org.assertj.core.api.Assertions.assertThat(captureCreateRequest().missionAllocations())
        .containsExactly(new InventoryAllocationInput(missionId, 7.5d, null));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_personalWithBlankAmountAllocation_returns422() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "23")
                .param("personal", "true")
                .param("missionAllocations[0].targetId", UUID.randomUUID().toString())
                .param("missionAllocations[0].amount", "")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_PERSONAL_ASSIGNMENT"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_itemModeSingleOrderWithoutAmount_earmarksFullAmountAndNoMission()
      throws Exception {
    UUID gameItemId = UUID.randomUUID();
    UUID jobOrderId = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].gameItemId", gameItemId.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].amount", "4")
                .param("jobOrderAllocations[0].targetId", jobOrderId.toString())
                .param("jobOrderAllocations[0].amount", "")
                .param("missionAllocations[0].targetId", UUID.randomUUID().toString())
                .param("missionAllocations[0].amount", "")
                .param("source", "my"))
        .andExpect(status().isOk());

    InventoryItemCreateDto request = captureCreateRequest();
    org.assertj.core.api.Assertions.assertThat(request.jobOrderAllocations())
        .containsExactly(new InventoryAllocationInput(jobOrderId, 4d, null));
    org.assertj.core.api.Assertions.assertThat(request.missionAllocations()).isEmpty();
  }

  /**
   * Captures the single create payload the controller posted to the backend.
   *
   * @return the captured {@code /api/v1/inventory} create request.
   */
  private InventoryItemCreateDto captureCreateRequest() {
    org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.captor();
    verify(backendApiClient)
        .post(eq("/api/v1/inventory"), captor.capture(), eq(InventoryItemDto.class));
    return (InventoryItemCreateDto) captor.getValue();
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_bothCatalogReferences_returns422() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].gameItemId", UUID.randomUUID().toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_noCatalogReference_returns422() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_materialWithoutQuality_returns422() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_personalWithAssignment_returns422AndDoesNotCallBackend()
      throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("personal", "true")
                .param("jobOrderId", UUID.randomUUID().toString())
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_PERSONAL_ASSIGNMENT"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void addInventoryItemAjax_backendFailure_propagatesProblemJsonWithCode() throws Exception {
    when(backendApiClient.post(eq("/api/v1/inventory"), any(), eq(InventoryItemDto.class)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser
  void addInventoryItem_withoutHeader_fallsBackToClassicRedirect() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("source", "my"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/inventory?storage=my"));
  }

  @Test
  @WithMockUser
  void ordinaryCheckInRetainsTheExplicitProvisionSelectionAndObservedVersion() throws Exception {
    UUID order = UUID.randomUUID();
    UUID claim = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "3")
                .param("jobOrderAllocations[0].targetId", order.toString())
                .param("jobOrderAllocations[0].provisionClaimId", claim.toString())
                .param("jobOrderAllocations[0].provisionClaimVersion", "6"))
        .andExpect(status().isOk());
    var allocation = captureCreateRequest().jobOrderAllocations().getFirst();
    org.assertj.core.api.Assertions.assertThat(allocation.amount()).isEqualTo(3d);
    org.assertj.core.api.Assertions.assertThat(allocation.provision())
        .isEqualTo(
            new de.greluc.krt.profit.basetool.frontend.inventory.model.MaterialProvisionSelection(
                claim, 6L));
  }

  @Test
  @WithMockUser
  void severalEntriesAreBookedTogetherWithTheFieldsTheyShare() throws Exception {
    UUID secondMaterial = UUID.randomUUID();
    UUID secondLocation = UUID.randomUUID();
    UUID pool = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", secondMaterial.toString())
                .param("entries[1].locationId", secondLocation.toString())
                .param("entries[1].quality", "750")
                .param("entries[1].amount", "2.5")
                .param("owningOrgUnitId", pool.toString())
                .param("mergeStock", "true")
                .param("source", "my"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.targetUrl").value("/inventory?storage=my"));

    InventoryItemBatchCreateDto batch = captureBatchRequest();
    assertThat(batch.items())
        .extracting(InventoryItemCreateDto::materialId)
        .containsExactly(MATERIAL_ID, secondMaterial);
    assertThat(batch.items())
        .extracting(InventoryItemCreateDto::locationId)
        .containsExactly(LOCATION_ID, secondLocation);
    assertThat(batch.items()).extracting(InventoryItemCreateDto::quality).containsExactly(100, 750);
    assertThat(batch.items()).extracting(InventoryItemCreateDto::amount).containsExactly(5d, 2.5d);
    assertThat(batch.items())
        .allSatisfy(item -> {
          assertThat(item.owningOrgUnitId()).isEqualTo(pool);
          assertThat(item.mergeStock()).isTrue();
          assertThat(item.jobOrderId()).isNull();
          assertThat(item.missionId()).isNull();
          assertThat(item.jobOrderAllocations()).isEmpty();
          assertThat(item.missionAllocations()).isEmpty();
        });
    verify(backendApiClient, never())
        .post(eq("/api/v1/inventory"), any(), eq(InventoryItemDto.class));
  }

  @Test
  @WithMockUser
  void severalGameItemsAreBookedTogetherWithoutQualityOrMergeOptIn() throws Exception {
    UUID firstItem = UUID.randomUUID();
    UUID secondItem = UUID.randomUUID();
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].gameItemId", firstItem.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].amount", "1")
                .param("entries[1].gameItemId", secondItem.toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].amount", "4")
                .param("mergeStock", "true")
                .param("source", "my"))
        .andExpect(status().isOk());

    InventoryItemBatchCreateDto batch = captureBatchRequest();
    assertThat(batch.items())
        .extracting(InventoryItemCreateDto::gameItemId)
        .containsExactly(firstItem, secondItem);
    assertThat(batch.items())
        .allSatisfy(item -> {
          assertThat(item.materialId()).isNull();
          assertThat(item.quality()).isNull();
          assertThat(item.mergeStock()).isFalse();
        });
  }

  @Test
  @WithMockUser
  void severalEntriesWithAnOrderAllocationAreRefusedWithoutABackendCall() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", MATERIAL_ID.toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].quality", "200")
                .param("entries[1].amount", "1")
                .param("jobOrderAllocations[0].targetId", UUID.randomUUID().toString())
                .param("jobOrderAllocations[0].amount", "")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_ALLOCATION_SINGLE_ENTRY"));

    verify(backendApiClient, never()).post(anyString(), any(), any());
  }

  @Test
  @WithMockUser
  void severalEntriesWithAMissionAreRefusedWithoutABackendCall() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", MATERIAL_ID.toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].quality", "200")
                .param("entries[1].amount", "1")
                .param("missionId", UUID.randomUUID().toString())
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVENTORY_ALLOCATION_SINGLE_ENTRY"));

    verify(backendApiClient, never()).post(anyString(), any(), any());
  }

  @Test
  @WithMockUser
  void anIncompleteSecondEntryIsRefusedWithoutABackendCall() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", MATERIAL_ID.toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].amount", "1")
                .param("source", "my"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), any());
  }

  @Test
  @WithMockUser
  void moreEntriesThanTheLimitAreRefusedWithoutABackendCall() throws Exception {
    var request =
        post("/inventory/input")
            .header("X-Requested-With", "XMLHttpRequest")
            .with(csrf())
            .param("source", "my");
    for (int index = 0; index <= InventoryForm.MAX_ENTRIES; index++) {
      request
          .param("entries[" + index + "].materialId", MATERIAL_ID.toString())
          .param("entries[" + index + "].locationId", LOCATION_ID.toString())
          .param("entries[" + index + "].quality", "100")
          .param("entries[" + index + "].amount", "1");
    }

    mockMvc
        .perform(request)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), any());
  }

  @Test
  @WithMockUser
  void aRefusedEntryOfTheBatchIsNamedInTheRelayedProblem() throws Exception {
    byte[] problem =
        """
        {"status":400,"code":"CATALOGUE_MATERIAL_RETIRED","detail":"retired","entry":2}
        """
            .getBytes(StandardCharsets.UTF_8);
    WebClientResponseException response =
        new WebClientResponseException(
            400, "Bad Request", HttpHeaders.EMPTY, problem, StandardCharsets.UTF_8);
    when(backendApiClient.post(eq("/api/v1/inventory/batch"), any(), eq(Void.class)))
        .thenThrow(
            new BackendServiceException(
                "retired",
                response,
                400,
                "CATALOGUE_MATERIAL_RETIRED",
                null,
                Collections.emptyList(),
                "retired"));

    mockMvc
        .perform(
            post("/inventory/input")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", UUID.randomUUID().toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].quality", "100")
                .param("entries[1].amount", "1")
                .param("source", "my"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_MATERIAL_RETIRED"))
        .andExpect(jsonPath("$.entry").value(2));
  }

  @Test
  @WithMockUser
  void severalEntriesWithoutTheHeaderAreBookedTogetherAndRedirect() throws Exception {
    mockMvc
        .perform(
            post("/inventory/input")
                .with(csrf())
                .param("entries[0].materialId", MATERIAL_ID.toString())
                .param("entries[0].locationId", LOCATION_ID.toString())
                .param("entries[0].quality", "100")
                .param("entries[0].amount", "5")
                .param("entries[1].materialId", MATERIAL_ID.toString())
                .param("entries[1].locationId", LOCATION_ID.toString())
                .param("entries[1].quality", "300")
                .param("entries[1].amount", "2")
                .param("source", "my"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/inventory?storage=my"));

    assertThat(captureBatchRequest().items()).hasSize(2);
  }

  /**
   * Captures the batch payload the controller posted to the backend.
   *
   * @return the captured {@code /api/v1/inventory/batch} request.
   */
  private InventoryItemBatchCreateDto captureBatchRequest() {
    org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.captor();
    verify(backendApiClient).post(eq("/api/v1/inventory/batch"), captor.capture(), eq(Void.class));
    return (InventoryItemBatchCreateDto) captor.getValue();
  }
}
