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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipRequestDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC tests for the AJAX hangar write endpoints ({@link HangarPageController#addShipAjax}, {@code
 * updateShipAjax}, {@code deleteShipAjax}, {@code setHomeLocationAjax}): success answers {@code
 * 204}, a missing field {@code 422} without a backend call, a backend lock conflict is relayed as
 * {@code 409} {@code problem+json}, and a header-less POST still reaches the redirect handler,
 * which flashes a busy refusal's own message.
 */
@SpringBootTest
class HangarWriteAjaxControllerTest {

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
  void addShipAjax_valid_forwardsToBackendAndReturnsNoContent() throws Exception {
    String body =
        "{\"name\":\"My Titan\",\"shipTypeId\":\""
            + UUID.randomUUID()
            + "\",\"insurance\":\"LTI\",\"locationId\":null,\"fitted\":false,\"origin\":\"PLEDGE\"}";

    mockMvc
        .perform(
            post("/hangar/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isNoContent());

    verify(backendApiClient).post(eq("/api/v1/hangar/ships"), any(), eq(ShipDto.class));
  }

  @Test
  @WithMockUser
  void addShipAjax_missingInsurance_returns422AndDoesNotCallBackend() throws Exception {
    String body =
        "{\"name\":\"My Titan\",\"shipTypeId\":\""
            + UUID.randomUUID()
            + "\",\"insurance\":\"\",\"fitted\":false}";

    mockMvc
        .perform(
            post("/hangar/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipDto.class));
  }

  @Test
  @WithMockUser
  void updateShipAjax_backendOptimisticLock_propagatesProblemJsonWithCode() throws Exception {
    UUID id = UUID.randomUUID();
    when(backendApiClient.put(eq("/api/v1/hangar/ships/{id}"), any(), eq(ShipDto.class), eq(id)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    String body =
        "{\"name\":\"My Titan\",\"shipTypeId\":\""
            + UUID.randomUUID()
            + "\",\"insurance\":\"LTI\",\"fitted\":true,\"version\":0}";

    mockMvc
        .perform(
            post("/hangar/" + id + "/update")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser
  void deleteShipAjax_valid_forwardsToBackendAndReturnsNoContent() throws Exception {
    UUID id = UUID.randomUUID();

    mockMvc
        .perform(
            post("/hangar/" + id + "/delete")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient).delete(eq("/api/v1/hangar/ships/{id}"), eq(Void.class), eq(id));
  }

  @Test
  @WithMockUser
  void setHomeLocationAjax_valid_forwardsToBackendAndReturnsNoContent() throws Exception {
    mockMvc
        .perform(
            post("/hangar/home-location")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"locationId\":\"" + UUID.randomUUID() + "\"}"))
        .andExpect(status().isNoContent());

    verify(backendApiClient).post(eq("/api/v1/hangar/ships/home-location"), any(), eq(Void.class));
  }

  @Test
  @WithMockUser
  void changeShipOrgUnitAjax_valid_forwardsTheUnitAndCounterAndReturnsNoContent() throws Exception {
    UUID id = UUID.randomUUID();
    UUID unit = UUID.randomUUID();

    mockMvc
        .perform(
            post("/hangar/" + id + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":\"" + unit + "\",\"owningOrgUnitVersion\":3}"))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/ships/{id}/org-unit"),
            eq(new ShipOrgUnitRequestDto(unit, 3L)),
            eq(ShipDto.class),
            eq(id));
  }

  @Test
  @WithMockUser
  void changeShipOrgUnitAjax_withoutCounter_returns422AndDoesNotCallBackend() throws Exception {
    mockMvc
        .perform(
            post("/hangar/" + UUID.randomUUID() + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":null}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).put(anyString(), any(), eq(ShipDto.class), any());
  }

  @Test
  @WithMockUser
  void changeShipOrgUnitAjax_backendConflict_isRelayedAs409() throws Exception {
    UUID id = UUID.randomUUID();
    when(backendApiClient.put(
            eq("/api/v1/hangar/ships/{id}/org-unit"), any(), eq(ShipDto.class), eq(id)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post("/hangar/" + id + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":null,\"owningOrgUnitVersion\":0}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser
  void bulkChangeShipOrgUnitAjax_valid_forwardsTheSelectionAndReturnsTheCounts() throws Exception {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    UUID unit = UUID.randomUUID();
    when(backendApiClient.post(
            eq("/api/v1/hangar/ships/bulk-org-unit"), any(), eq(ShipBulkOrgUnitResultDto.class)))
        .thenReturn(new ShipBulkOrgUnitResultDto(1, 1));

    mockMvc
        .perform(
            post("/hangar/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipIds\":[\""
                        + first
                        + "\",\""
                        + second
                        + "\"],\"orgUnitId\":\""
                        + unit
                        + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(1))
        .andExpect(jsonPath("$.skipped").value(1));

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/ships/bulk-org-unit"),
            eq(new ShipBulkOrgUnitRequestDto(List.of(first, second), unit)),
            eq(ShipBulkOrgUnitResultDto.class));
  }

  @Test
  @WithMockUser
  void bulkChangeShipOrgUnitAjax_emptySelection_returns422AndDoesNotCallBackend() throws Exception {
    mockMvc
        .perform(
            post("/hangar/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[],\"orgUnitId\":null}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipBulkOrgUnitResultDto.class));
  }

  @Test
  @WithMockUser
  void bulkChangeShipOrgUnitAjax_foreignShip_isRelayedAs403() throws Exception {
    when(backendApiClient.post(
            eq("/api/v1/hangar/ships/bulk-org-unit"), any(), eq(ShipBulkOrgUnitResultDto.class)))
        .thenThrow(
            new BackendServiceException(
                "forbidden", null, 403, "ACCESS_DENIED", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post("/hangar/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + UUID.randomUUID() + "\"],\"orgUnitId\":null}"))
        .andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser
  void addShipAjax_withoutAChosenOrigin_returns422AndDoesNotCallBackend() throws Exception {
    for (String origin : List.of("", ",\"origin\":\"UNKNOWN\"", ",\"origin\":\"BOUGHT\"")) {
      mockMvc
          .perform(
              post("/hangar/add")
                  .header("X-Requested-With", "XMLHttpRequest")
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"shipTypeId\":\""
                          + UUID.randomUUID()
                          + "\",\"insurance\":\"LTI\",\"fitted\":false"
                          + origin
                          + "}"))
          .andExpect(status().is(422))
          .andExpect(jsonPath("$.code").value("VALIDATION"));
    }

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipDto.class));
  }

  @Test
  @WithMockUser
  void addShipAjax_forwardsTheChosenOrigin_andAnUpdateWithoutOneKeepsIt() throws Exception {
    UUID type = UUID.randomUUID();
    UUID id = UUID.randomUUID();
    String ship = "{\"shipTypeId\":\"" + type + "\",\"insurance\":\"LTI\",\"fitted\":false";

    mockMvc
        .perform(
            post("/hangar/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(ship + ",\"origin\":\"IN_GAME\"}"))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(
            post("/hangar/" + id + "/update")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(ship + ",\"version\":2}"))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/ships"),
            eq(new ShipRequestDto(null, type, "LTI", null, false, null, null, "IN_GAME")),
            eq(ShipDto.class));
    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/ships/{id}"),
            eq(new ShipRequestDto(null, type, "LTI", null, false, 2L, null, null)),
            eq(ShipDto.class),
            eq(id));
  }

  @Test
  @WithMockUser
  void bulkChangeShipOriginAjax_valid_forwardsTheSelectionAndReturnsTheCounts() throws Exception {
    UUID first = UUID.randomUUID();
    when(backendApiClient.post(
            eq("/api/v1/hangar/ships/bulk-origin"), any(), eq(ShipBulkOriginResultDto.class)))
        .thenReturn(new ShipBulkOriginResultDto(1, 0));

    mockMvc
        .perform(
            post("/hangar/bulk-origin")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + first + "\"],\"origin\":\"IN_GAME\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(1));

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/ships/bulk-origin"),
            eq(new ShipBulkOriginRequestDto(List.of(first), "IN_GAME")),
            eq(ShipBulkOriginResultDto.class));
  }

  @Test
  @WithMockUser
  void bulkChangeShipOriginAjax_emptyOrUnknown_returns422AndDoesNotCallBackend() throws Exception {
    for (String body :
        List.of(
            "{\"shipIds\":[],\"origin\":\"PLEDGE\"}",
            "{\"shipIds\":[\"" + UUID.randomUUID() + "\"],\"origin\":\"UNKNOWN\"}",
            "{\"shipIds\":[\"" + UUID.randomUUID() + "\"]}")) {
      mockMvc
          .perform(
              post("/hangar/bulk-origin")
                  .header("X-Requested-With", "XMLHttpRequest")
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body))
          .andExpect(status().is(422))
          .andExpect(jsonPath("$.code").value("VALIDATION"));
    }

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipBulkOriginResultDto.class));
  }

  @Test
  @WithMockUser
  void addShip_withoutAjaxHeader_routesToClassicRedirectFallback() throws Exception {
    mockMvc
        .perform(
            post("/hangar/add")
                .with(csrf())
                .param("shipTypeId", UUID.randomUUID().toString())
                .param("insurance", "LTI")
                .param("origin", "IN_GAME"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/hangar"));
  }

  /**
   * The form fallbacks of add, edit and delete answer {@code 409 HANGAR_LOANERS_BUSY} with the
   * refusal's own message, as the AJAX path does, and every other failure with their own
   * (REQ-HANGAR-036).
   */
  @Test
  @WithMockUser
  void theFormFallbacksShowTheBusyRefusalsOwnMessage() throws Exception {
    UUID id = UUID.randomUUID();
    BackendServiceException busy =
        new BackendServiceException(
            "busy", null, 409, "HANGAR_LOANERS_BUSY", null, Collections.emptyList(), null);
    when(backendApiClient.post(eq("/api/v1/hangar/ships"), any(), eq(ShipDto.class)))
        .thenThrow(busy);
    when(backendApiClient.put(eq("/api/v1/hangar/ships/{id}"), any(), eq(ShipDto.class), eq(id)))
        .thenThrow(busy);
    when(backendApiClient.delete(eq("/api/v1/hangar/ships/{id}"), eq(Void.class), eq(id)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post("/hangar/add")
                .with(csrf())
                .param("shipTypeId", UUID.randomUUID().toString())
                .param("insurance", "LTI")
                .param("origin", "IN_GAME"))
        .andExpect(redirectedUrl("/hangar"))
        .andExpect(flash().attribute("errorToast", "error.hangar.loanersBusy"));
    mockMvc
        .perform(
            post("/hangar/" + id + "/update")
                .with(csrf())
                .param("shipTypeId", UUID.randomUUID().toString())
                .param("insurance", "LTI")
                .param("version", "2"))
        .andExpect(redirectedUrl("/hangar"))
        .andExpect(flash().attribute("errorToast", "error.hangar.loanersBusy"));
    mockMvc
        .perform(post("/hangar/" + id + "/delete").with(csrf()))
        .andExpect(redirectedUrl("/hangar"))
        .andExpect(flash().attribute("errorToast", "error.hangar.ship.delete"));
  }
}
