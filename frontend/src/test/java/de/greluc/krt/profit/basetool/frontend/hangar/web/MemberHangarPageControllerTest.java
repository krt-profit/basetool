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

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipRequestDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.SquadronReferenceDto;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Set;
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
 * MVC tests for the admin member hangar (REQ-HANGAR-011, REQ-HANGAR-012): only an admin reaches the
 * page and its writes, the page lists the member's ships with their unit actions, and every write
 * goes to the member's admin path.
 */
@SpringBootTest
class MemberHangarPageControllerTest {

  private static final UUID MEMBER = UUID.fromString("4e5f6a7b-8c9d-4e0f-8a1b-3c4d5e6f7a8b");
  private static final UUID SHIP = UUID.fromString("0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");
  private static final String BASE = "/admin/members/" + MEMBER + "/hangar";
  private static final String SHIPS_READ =
      "/api/v1/hangar/admin/users/{userId}/ships?page=0&size=50";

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
  @WithMockUser(roles = "ADMIN")
  void adminSeesTheMembersShipsUnderTheMembersName() throws Exception {
    ShipTypeDto type =
        new ShipTypeDto(
            UUID.randomUUID(),
            "Cutlass Black",
            new ManufacturerDto(UUID.randomUUID(), "Drake", "DRAK", null, null, null, false),
            "Cutlass",
            new BigDecimal("0"),
            false);
    ShipDto ship =
        new ShipDto(
            SHIP,
            "Iron Mule",
            type,
            "LTI",
            null,
            true,
            null,
            null,
            3L,
            0L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));
    when(backendApiClient.get(eq("/api/v1/users/{id}"), eq(UserDto.class), eq(MEMBER)))
        .thenReturn(member());

    mockMvc
        .perform(get(BASE))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/member-hangar"))
        .andExpect(content().string(containsString("Pilot Alpha")))
        .andExpect(content().string(containsString("Iron Mule")))
        .andExpect(content().string(containsString("data-testid=\"member-hangar-add\"")))
        .andExpect(content().string(containsString("data-version=\"3\"")))
        .andExpect(content().string(containsString("data-live-sync-topic=\"hangar:" + MEMBER)));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void ownerPickerOfAMemberWithSeveralUnitsIsRequiredAndStartsEmpty() throws Exception {
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    when(backendApiClient.get(
            eq("/api/v1/org-units/members/{id}/memberships?allKinds=true&ownerPicker=true"),
            anyTypeRef(),
            eq(MEMBER)))
        .thenReturn(
            List.of(
                new OrgUnitMembershipOptionDto(UUID.randomUUID(), "Alpha", "ALP", "SQUADRON"),
                new OrgUnitMembershipOptionDto(
                    UUID.randomUUID(), "Sondereinheit", "SE", "SPECIAL_COMMAND")));

    mockMvc
        .perform(get(BASE))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<select id=\"owningOrgUnitId\" name=\"owningOrgUnitId\""
                            + " required=\"required\">\\s*<option value=\"\">.*")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void shipDialogOffersOnlyManufacturersOfHoldableShipTypes() throws Exception {
    ManufacturerDto drake =
        new ManufacturerDto(
            UUID.randomUUID(), "Drake Interplanetary", "DRAK", null, null, null, false);
    ManufacturerDto weaponsOnly =
        new ManufacturerDto(UUID.randomUUID(), "Behring", "BEHR", null, null, null, false);
    ShipTypeDto cutlass =
        new ShipTypeDto(UUID.randomUUID(), "Cutlass Black", drake, null, BigDecimal.ZERO, false);
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(cutlass), 0, 1000, 1, 1, List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.MANUFACTURERS), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(weaponsOnly, drake), 0, 1000, 2, 1, List.of()));

    mockMvc
        .perform(get(BASE))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<select id=\"member-ship-manufacturer\".*?<option value=\""
                            + drake.id()
                            + "\">Drake Interplanetary</option>.*")))
        .andExpect(content().string(not(containsString(weaponsOnly.id().toString()))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void resultsFragmentRendersOnlyTheShipList() throws Exception {
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    mockMvc
        .perform(get(BASE).param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/member-hangar :: memberHangarResults"))
        .andExpect(content().string(not(containsString("<html"))));
  }

  /**
   * The search of „Meine Schiffe" narrows the member's list, the head count and the kind counts,
   * fills the search box and stays in the paging links beside the kind filter (REQ-HANGAR-011).
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void theSearchNarrowsTheListAndItsCounts_andStaysInThePagingLinks() throws Exception {
    String ships = "/api/v1/hangar/admin/users/{userId}/ships";
    ShipDto ship =
        new ShipDto(
            SHIP,
            "Iron Mule",
            null,
            "LTI",
            null,
            true,
            null,
            null,
            3L,
            0L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(
            eq(ships + "?page=0&size=50&kind=LOANER&search={search}"),
            anyTypeRef(),
            eq(MEMBER),
            eq("Cutlass")))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 120, 3, List.of()));
    when(backendApiClient.get(
            eq(ships + "?page=0&size=1&search={search}"), anyTypeRef(), eq(MEMBER), eq("Cutlass")))
        .thenReturn(new PageResponse<>(List.of(), 0, 1, 130, 130, List.of()));
    when(backendApiClient.get(
            eq(ships + "?page=0&size=1&kind=SHIP&search={search}"),
            anyTypeRef(),
            eq(MEMBER),
            eq("Cutlass")))
        .thenReturn(new PageResponse<>(List.of(), 0, 1, 10, 10, List.of()));

    mockMvc
        .perform(get(BASE).param("search", " Cutlass ").param("kind", "LOANER"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<input type=\"search\" id=\"member-hangar-ship-filter\""
                            + " name=\"search\" value=\"Cutlass\".*")))
        .andExpect(
            content().string(containsString(BASE + "?search=Cutlass&amp;kind=LOANER&amp;page=1")))
        .andExpect(content().string(matchesPattern("(?s).*id=\"member-hangar-count\"[^>]*>130<.*")))
        .andExpect(content().string(containsString("data-kind-ship=\"10\"")))
        .andExpect(content().string(containsString("data-kind-loaner=\"120\"")))
        .andExpect(content().string(containsString("Iron Mule")));
  }

  /** A search without a match offers to clear the filter instead of the empty hangar's text. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void aSearchWithoutAMatchOffersToClearTheFilter() throws Exception {
    mockMvc
        .perform(get(BASE).param("search", "Nothing").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"empty-state-action\"")))
        .andExpect(content().string(containsString("href=\"" + BASE + "?size=50\"")));
  }

  /**
   * The switch „Ausgeblendete Loaner zeigen" counts as a filter, as on „Meine Schiffe": an empty
   * list under it offers to clear the filter instead of the empty hangar's text (REQ-HANGAR-011,
   * REQ-HANGAR-044).
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void theHiddenLoanerSwitchCountsAsAFilterWhenTheListIsEmpty() throws Exception {
    mockMvc
        .perform(get(BASE).param("hidden", "true").param("fragment", "results").param("lang", "en"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("No results for this search.")))
        .andExpect(content().string(containsString("data-testid=\"empty-state-action\"")))
        .andExpect(content().string(containsString("href=\"" + BASE + "?size=50\"")))
        .andExpect(content().string(not(containsString("No ships in this hangar"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aShipAPendingRelocationLocksCarriesTheChipAndKeepsTheAdminsActions() throws Exception {
    ShipTypeDto type =
        new ShipTypeDto(
            UUID.randomUUID(),
            "Cutlass Black",
            new ManufacturerDto(UUID.randomUUID(), "Drake", "DRAK", null, null, null, false),
            "Cutlass",
            new BigDecimal("0"),
            false);
    ShipDto ship =
        new ShipDto(
            SHIP,
            "Iron Mule",
            type,
            "LTI",
            null,
            true,
            null,
            null,
            3L,
            0L,
            null,
            null,
            true,
            false);
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));
    when(backendApiClient.get(eq("/api/v1/users/{id}"), eq(UserDto.class), eq(MEMBER)))
        .thenReturn(member());

    mockMvc
        .perform(get(BASE).param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"relocation-pending-chip\"")))
        .andExpect(content().string(containsString("data-trigger=\"member-hangar-edit\"")))
        .andExpect(content().string(containsString("data-trigger=\"member-hangar-change-unit\"")));
  }

  /**
   * The admin's ship dialog offers concept ships in their own group with the concept hints, and a
   * concept ship's row carries its chip, „–" for its status and its type status for the dialog
   * (REQ-HANGAR-011, REQ-HANGAR-017).
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void aConceptShipIsOfferedAndShownAsOnMyShips() throws Exception {
    ShipTypeDto kraken =
        new ShipTypeDto(
            UUID.randomUUID(),
            "Kraken",
            null,
            null,
            BigDecimal.ZERO,
            false,
            null,
            false,
            null,
            false,
            true,
            ShipTypeStatus.CONCEPT_SHIP,
            ConceptOverrideDto.AUTOMATIC);
    ShipDto ship =
        new ShipDto(
            SHIP, "Kraken", kraken, "LTI", null, false, null, null, 3L, 0L, null, null, false,
            false);
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(kraken), 0, 1000, 1, 1, List.of()));

    mockMvc
        .perform(get(BASE))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"ship-type-group-concept\"")))
        .andExpect(content().string(containsString("data-testid=\"ship-concept-hint\"")))
        .andExpect(content().string(containsString("id=\"member-ship-fitted-row\"")))
        .andExpect(content().string(containsString("data-testid=\"ship-origin-concept-hint\"")))
        .andExpect(content().string(containsString("data-testid=\"type-status-concept-ship\"")))
        .andExpect(content().string(containsString("data-testid=\"hangar-ship-no-readiness\"")))
        .andExpect(content().string(containsString("data-type-status=\"CONCEPT_SHIP\"")));
  }

  @Test
  @WithMockUser
  void nonAdminIsRefusedThePageAndTheWrites() throws Exception {
    mockMvc.perform(get(BASE)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/delete")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).get(anyString(), anyTypeRef(), any());
    verify(backendApiClient, never()).delete(anyString(), eq(Void.class), any(), any());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void addPostsToTheMembersShipsWithThePickedUnit() throws Exception {
    UUID type = UUID.randomUUID();
    UUID unit = UUID.randomUUID();
    String body =
        "{\"name\":\"Kestrel\",\"shipTypeId\":\""
            + type
            + "\",\"insurance\":\"LTI\",\"fitted\":true,\"version\":7,\"owningOrgUnitId\":\""
            + unit
            + "\",\"origin\":\"IN_GAME\"}";

    mockMvc
        .perform(
            post(BASE + "/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/admin/users/{userId}/ships"),
            argThat((ShipRequestDto r) ->
                type.equals(r.shipTypeId())
                    && unit.equals(r.owningOrgUnitId())
                    && "IN_GAME".equals(r.origin())
                    && r.version() == null),
            eq(ShipDto.class),
            eq(MEMBER));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void addWithoutInsuranceIsRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipTypeId\":\"" + UUID.randomUUID() + "\",\"insurance\":\" \"}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipDto.class), any());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void updateCarriesTheVersionAndNeverTheUnit() throws Exception {
    String body =
        "{\"name\":\"Kestrel\",\"shipTypeId\":\""
            + UUID.randomUUID()
            + "\",\"insurance\":\"0\",\"fitted\":false,\"version\":5,\"owningOrgUnitId\":\""
            + UUID.randomUUID()
            + "\"}";

    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/update")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/admin/users/{userId}/ships/{shipId}"),
            argThat((ShipRequestDto r) ->
                Long.valueOf(5L).equals(r.version()) && r.owningOrgUnitId() == null),
            eq(ShipDto.class),
            eq(MEMBER),
            eq(SHIP));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void updateConflictIsRelayedAsProblemJson() throws Exception {
    when(backendApiClient.put(
            eq("/api/v1/hangar/admin/users/{userId}/ships/{shipId}"),
            any(),
            eq(ShipDto.class),
            eq(MEMBER),
            eq(SHIP)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/update")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipTypeId\":\""
                        + UUID.randomUUID()
                        + "\",\"insurance\":\"LTI\",\"fitted\":true,\"version\":0}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void deleteGoesToTheMembersShip() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/delete")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .delete(
            eq("/api/v1/hangar/admin/users/{userId}/ships/{shipId}"),
            eq(Void.class),
            eq(MEMBER),
            eq(SHIP));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void unitActionsOfferTheMembersUnitsAndCarryTheUnitCounter() throws Exception {
    UUID unit = UUID.randomUUID();
    ShipDto ship =
        new ShipDto(
            SHIP,
            "Iron Mule",
            null,
            "LTI",
            null,
            true,
            null,
            new SquadronReferenceDto(unit, "Sondereinheit", "SE"),
            3L,
            4L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(eq(SHIPS_READ), anyTypeRef(), eq(MEMBER)))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));
    when(backendApiClient.get(
            eq("/api/v1/org-units/members/{id}/memberships?allKinds=true&ownerPicker=true"),
            anyTypeRef(),
            eq(MEMBER)))
        .thenReturn(
            List.of(
                new OrgUnitMembershipOptionDto(unit, "Sondereinheit", "SE", "SPECIAL_COMMAND")));

    mockMvc
        .perform(get(BASE))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"member-hangar-change-unit\"")))
        .andExpect(
            content().string(containsString("data-action=\"" + BASE + "/" + SHIP + "/org-unit\"")))
        .andExpect(content().string(containsString("data-org-unit-version=\"4\"")))
        .andExpect(content().string(containsString("id=\"member-hangar-select-all\"")))
        .andExpect(content().string(containsString("data-testid=\"member-hangar-check\"")))
        .andExpect(content().string(containsString("id=\"member-hangar-selection-bar\"")))
        .andExpect(content().string(containsString("id=\"member-ship-unit-modal\"")))
        .andExpect(
            content().string(containsString("data-bulk-action=\"" + BASE + "/bulk-org-unit\"")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<select id=\"member-ship-unit-select\".*?<option value=\""
                            + unit
                            + "\">Sondereinheit \\(SE\\)</option>.*")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void unitChangeGoesToTheMembersShipWithTheCounter() throws Exception {
    UUID unit = UUID.randomUUID();

    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":\"" + unit + "\",\"owningOrgUnitVersion\":2}"))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/admin/users/{userId}/ships/{shipId}/org-unit"),
            argThat((ShipOrgUnitRequestDto r) ->
                unit.equals(r.orgUnitId()) && Long.valueOf(2L).equals(r.owningOrgUnitVersion())),
            eq(ShipDto.class),
            eq(MEMBER),
            eq(SHIP));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void unitChangeWithoutCounterIsRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":null}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).put(anyString(), any(), eq(ShipDto.class), any(), any());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void unitChangeConflictIsRelayedAsProblemJson() throws Exception {
    when(backendApiClient.put(
            eq("/api/v1/hangar/admin/users/{userId}/ships/{shipId}/org-unit"),
            any(),
            eq(ShipDto.class),
            eq(MEMBER),
            eq(SHIP)))
        .thenThrow(
            new BackendServiceException(
                "conflict", null, 409, "OPTIMISTIC_LOCK", null, Collections.emptyList(), null));

    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":null,\"owningOrgUnitVersion\":0}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void bulkUnitChangeGoesToTheMembersShipsAndAnswersTheCounts() throws Exception {
    UUID other = UUID.randomUUID();
    when(backendApiClient.post(
            eq("/api/v1/hangar/admin/users/{userId}/ships/bulk-org-unit"),
            any(),
            eq(ShipBulkOrgUnitResultDto.class),
            eq(MEMBER)))
        .thenReturn(new ShipBulkOrgUnitResultDto(1, 1));

    mockMvc
        .perform(
            post(BASE + "/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + SHIP + "\",\"" + other + "\"],\"orgUnitId\":null}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(1))
        .andExpect(jsonPath("$.skipped").value(1));

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/admin/users/{userId}/ships/bulk-org-unit"),
            argThat((ShipBulkOrgUnitRequestDto r) ->
                r.shipIds().equals(List.of(SHIP, other)) && r.orgUnitId() == null),
            eq(ShipBulkOrgUnitResultDto.class),
            eq(MEMBER));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void bulkUnitChangeOfAnEmptySelectionIsRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[],\"orgUnitId\":null}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never())
        .post(anyString(), any(), eq(ShipBulkOrgUnitResultDto.class), any());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void addWithoutAChosenOriginIsRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/add")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipTypeId\":\""
                        + UUID.randomUUID()
                        + "\",\"insurance\":\"LTI\",\"origin\":\"UNKNOWN\"}"))
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    verify(backendApiClient, never()).post(anyString(), any(), eq(ShipDto.class), any());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void bulkOriginChangeGoesToTheMembersShipsAndAnswersTheCounts() throws Exception {
    when(backendApiClient.post(
            eq("/api/v1/hangar/admin/users/{userId}/ships/bulk-origin"),
            any(),
            eq(ShipBulkOriginResultDto.class),
            eq(MEMBER)))
        .thenReturn(new ShipBulkOriginResultDto(1, 0));

    mockMvc
        .perform(
            post(BASE + "/bulk-origin")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + SHIP + "\"],\"origin\":\"PLEDGE\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(1));

    verify(backendApiClient)
        .post(
            eq("/api/v1/hangar/admin/users/{userId}/ships/bulk-origin"),
            eq(new ShipBulkOriginRequestDto(List.of(SHIP), "PLEDGE")),
            eq(ShipBulkOriginResultDto.class),
            eq(MEMBER));
  }

  @Test
  @WithMockUser
  void nonAdminIsRefusedTheBulkOriginChange() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/bulk-origin")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + SHIP + "\"],\"origin\":\"PLEDGE\"}"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never())
        .post(anyString(), any(), eq(ShipBulkOriginResultDto.class), any());
  }

  @Test
  @WithMockUser
  void nonAdminIsRefusedTheUnitChanges() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/" + SHIP + "/org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":null,\"owningOrgUnitVersion\":0}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/bulk-org-unit")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipIds\":[\"" + SHIP + "\"],\"orgUnitId\":null}"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).put(anyString(), any(), eq(ShipDto.class), any(), any());
    verify(backendApiClient, never())
        .post(anyString(), any(), eq(ShipBulkOrgUnitResultDto.class), any());
  }

  /**
   * A member record whose effective name the page head shows.
   *
   * @return the member
   */
  private static UserDto member() {
    return new UserDto(
        MEMBER,
        "pilot",
        "Pilot Alpha",
        "Pilot Alpha",
        null,
        1,
        null,
        Set.of(),
        Set.of(),
        null,
        false,
        false,
        true,
        null,
        null,
        0L,
        null,
        null);
  }
}
