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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapLinkRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapObjectAdminDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapObjectRefDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapPlaceLinkDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapProposalDismissalRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapStorageDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapStorageProposalDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapSurfaceTypeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapUexPlaceDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapVisibilityRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CacheDomain;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The admin starmap page over MVC (REQ-P4K-034…038, REQ-P4K-086): the page shell for an admin, the
 * object, link and proposal lists relayed with their filters, the visibility override, the link
 * change, the storage place create and the proposal dismissal relayed to the backend, and a stale
 * write passed through as {@code 409}.
 */
@SpringBootTest
class AdminStarmapControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/starmap";
  private static final String PAGING = "?page={page}&size={size}";
  private static final UUID OBJECT = UUID.fromString("00000000-0000-4000-8000-0000000000c1");
  private static final UUID ROW = UUID.fromString("00000000-0000-4000-8000-0000000000c2");
  private static final UUID PLACE = UUID.fromString("00000000-0000-4000-8000-0000000000c3");
  private static final UUID GUID = UUID.fromString("00000000-0000-4000-8000-0000000000c4");
  private static final UUID PLACE_GUID = UUID.fromString("00000000-0000-4000-8000-0000000000c5");
  private static final String DISMISSAL_BODY = "{\"starmapObjectGuid\":\"" + GUID + "\"}";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  private static <T> PageResponse<T> page(List<T> rows, int page) {
    return new PageResponse<>(rows, page, 25, rows.size(), 1, List.of());
  }

  /**
   * A visible moon of Stanton without a storage place.
   *
   * @param override the visibility override
   * @param version the object version
   * @param storagePlaceId the storage place, or {@code null}
   * @return the object
   */
  private static @NotNull StarmapObjectAdminDto daymar(
      @Nullable String override, long version, @Nullable UUID storagePlaceId) {
    return new StarmapObjectAdminDto(
        OBJECT,
        version,
        GUID,
        "Stanton2b_Daymar",
        "Moon",
        "Stanton",
        null,
        "Daymar",
        "Daymar",
        false,
        true,
        override,
        null,
        true,
        !"HIDDEN".equals(override),
        false,
        storagePlaceId,
        storagePlaceId == null ? null : "Lager Daymar",
        null,
        null);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePage_carriesEveryListEveryDialogAndTheScript() throws Exception {
    String html =
        mockMvc
            .perform(get("/admin/starmap").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "id=\"starmap-proposals\"",
            "id=\"starmap-proposals-pager\"",
            "Lagerort-Vorschläge",
            "'proposalDismissText'",
            "id=\"starmap-waiting\"",
            "id=\"starmap-waiting-pager\"",
            "Wartet auf ein Kartenobjekt",
            "id=\"starmap-objects\"",
            "id=\"starmap-objects-pager\"",
            "id=\"starmap-links\"",
            "id=\"starmap-links-kind\"",
            "id=\"starmap-links-unlinked\"",
            "id=\"starmap-storage-modal\"",
            "id=\"starmap-link-modal\"",
            "id=\"starmap-relink-modal\"",
            "id=\"starmap-relink-text\"",
            "data-relink-choice=\"MOVE\"",
            "data-relink-choice=\"LEAVE\"",
            "'joinText'",
            "'leaveText'",
            "'toastLeft'",
            "/js/catalogue/starmap.js",
            "window.krtStarmapI18n",
            "UEX-Verknüpfungen",
            "</html>")
        .containsPattern("<option value=\"CITY\" selected=\"selected\">Städte</option>")
        .contains("<option value=\"TERMINAL\">Terminals</option>");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMember_isRefused() throws Exception {
    mockMvc.perform(get("/admin/starmap")).andExpect(status().isForbidden());
    mockMvc.perform(get("/admin/starmap/objects")).andExpect(status().isForbidden());
    mockMvc.perform(get("/admin/starmap/storage-proposals")).andExpect(status().isForbidden());
    mockMvc.perform(get("/admin/starmap/waiting-places")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/starmap/storage-proposals/" + OBJECT + "/dismissal")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(DISMISSAL_BODY))
        .andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theObjectList_relaysOnlyTheFiltersGiven() throws Exception {
    when(backendApiClient.get(eq(BASE + "/objects" + PAGING), anyTypeRef(), eq(0), eq(25)))
        .thenReturn(page(List.of(daymar(null, 1L, null)), 0));
    when(backendApiClient.get(
            eq(BASE + "/objects" + PAGING + "&starSystem={starSystem}&type={type}&query={query}"),
            anyTypeRef(),
            eq(2),
            eq(25),
            eq("Stanton"),
            eq("Moon"),
            eq("Day")))
        .thenReturn(page(List.of(daymar(null, 1L, null)), 2));

    mockMvc
        .perform(get("/admin/starmap/objects").param("starSystem", " ").param("query", ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].className").value("Stanton2b_Daymar"))
        .andExpect(jsonPath("$.content[0].visible").value(true));
    mockMvc
        .perform(
            get("/admin/starmap/objects")
                .param("starSystem", "Stanton")
                .param("type", "Moon")
                .param("query", " Day ")
                .param("page", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(2));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aVisibilityOverride_returnsTheObject_andAStaleOneIsAConflict() throws Exception {
    String visibility = BASE + "/objects/{id}/visibility";
    when(backendApiClient.put(
            visibility,
            new StarmapVisibilityRequest("HIDDEN", 3L),
            StarmapObjectAdminDto.class,
            OBJECT))
        .thenReturn(daymar("HIDDEN", 4L, null));
    when(backendApiClient.put(
            visibility,
            new StarmapVisibilityRequest("HIDDEN", 2L),
            StarmapObjectAdminDto.class,
            OBJECT))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/visibility")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"override\":\"HIDDEN\",\"version\":3}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.visibilityOverride").value("HIDDEN"))
        .andExpect(jsonPath("$.visible").value(false))
        .andExpect(jsonPath("$.version").value(4));
    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/visibility")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"override\":\"HIDDEN\",\"version\":2}"))
        .andExpect(status().isConflict());
    verify(backendApiClient).evict(CacheDomain.LOCATION, CacheDomain.STARMAP);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aSurfaceType_returnsTheObject_andAStaleOneIsAConflict() throws Exception {
    String surfaceType = BASE + "/objects/{id}/surface-type";
    when(backendApiClient.put(
            surfaceType,
            new StarmapSurfaceTypeRequest("DESERT", 3L),
            StarmapObjectAdminDto.class,
            OBJECT))
        .thenReturn(daymar(null, 4L, null));
    when(backendApiClient.put(
            surfaceType,
            new StarmapSurfaceTypeRequest(null, 2L),
            StarmapObjectAdminDto.class,
            OBJECT))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/surface-type")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"surfaceType\":\"DESERT\",\"version\":3}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(4));
    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/surface-type")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"surfaceType\":null,\"version\":2}"))
        .andExpect(status().isConflict());
    verify(backendApiClient).evict(CacheDomain.STARMAP);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aStoragePlace_isCreatedOnItsObject_andADuplicateIsAConflict() throws Exception {
    UUID created = UUID.randomUUID();
    StoragePlaceCreateRequest expected =
        new StoragePlaceCreateRequest("Lager Daymar", null, false, true, OBJECT, GUID);
    when(backendApiClient.post("/api/v1/locations", expected, LocationDto.class))
        .thenReturn(
            new LocationDto(
                created, "Lager Daymar", null, false, true, 0L, OBJECT, "Daymar", "Daymar", null));
    StoragePlaceCreateRequest duplicate =
        new StoragePlaceCreateRequest("Zweitlager", null, false, false, OBJECT, GUID);
    when(backendApiClient.post("/api/v1/locations", duplicate, LocationDto.class))
        .thenThrow(new BackendServiceException("duplicate", null, 409));

    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/storage-place")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"  Lager Daymar \",\"description\":\" \",\"hidden\":false,"
                        + "\"homeLocation\":true,\"starmapObjectGuid\":\""
                        + GUID
                        + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(created.toString()))
        .andExpect(jsonPath("$.starmapObjectId").value(OBJECT.toString()));
    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/storage-place")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Zweitlager\",\"hidden\":false,\"homeLocation\":false,"
                        + "\"starmapObjectGuid\":\""
                        + GUID
                        + "\"}"))
        .andExpect(status().isConflict());
    verify(backendApiClient).evict(CacheDomain.LOCATION, CacheDomain.STARMAP);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aWriteWithoutTheGuidTheAdminSaw_asksToReloadThePageBeforeTheBackend() throws Exception {
    Map<String, String> writes =
        Map.of(
            "/objects/" + OBJECT + "/storage-place",
            "{\"name\":\"Lager\",\"hidden\":false,\"homeLocation\":false}",
            "/places/CITY/" + ROW + "/link",
            "{\"action\":\"SET\",\"starmapObjectId\":\"" + OBJECT + "\",\"expectedManual\":false}");
    for (Map.Entry<String, String> write : writes.entrySet()) {
      assertAsksToReload(
          post("/admin/starmap" + write.getKey())
              .contentType(MediaType.APPLICATION_JSON)
              .content(write.getValue()));
    }
    assertAsksToReload(post("/admin/starmap/storage-proposals/" + OBJECT + "/dismissal"));
    verifyNoInteractions(backendApiClient);
  }

  /**
   * Asserts that a write is refused with the message to reload the page, under a status the page's
   * scripts read as neither a refused name nor a conflict.
   *
   * @param write the write as an outdated page sends it
   */
  private void assertAsksToReload(@NotNull MockHttpServletRequestBuilder write) throws Exception {
    mockMvc
        .perform(write.with(csrf()).locale(Locale.GERMAN))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.status").value(422))
        .andExpect(jsonPath("$.code").value("OUTDATED_PAGE"))
        .andExpect(jsonPath("$.detail").value(containsString("Lade sie neu")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aStoragePlaceWithoutAName_isRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post("/admin/starmap/objects/" + OBJECT + "/storage-place")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\" \",\"hidden\":false,\"homeLocation\":false,"
                        + "\"starmapObjectGuid\":\""
                        + GUID
                        + "\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePlaceList_relaysTheKindTheSearchAndTheLinkFilter() throws Exception {
    StarmapPlaceLinkDto lorville =
        new StarmapPlaceLinkDto(
            "CITY", PLACE, "Lorville", "Stanton", null, null, null, false, null, null, null);
    when(backendApiClient.get(
            eq(BASE + "/places/{kind}" + PAGING + "&unlinkedOnly={unlinkedOnly}&query={query}"),
            anyTypeRef(),
            eq("CITY"),
            eq(1),
            eq(25),
            eq(true),
            eq("Lor")))
        .thenReturn(page(List.of(lorville), 1));

    mockMvc
        .perform(
            get("/admin/starmap/places/CITY")
                .param("query", "Lor")
                .param("unlinkedOnly", "true")
                .param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].name").value("Lorville"))
        .andExpect(jsonPath("$.content[0].manual").value(false));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aLinkChange_returnsTheRow_andAChangedLinkIsAConflict() throws Exception {
    String link = BASE + "/places/{kind}/{id}/link";
    when(backendApiClient.put(
            link,
            new StarmapLinkRequest(
                "SET", OBJECT, GUID, null, false, PLACE, PLACE_GUID, "LEAVE", true),
            StarmapPlaceLinkDto.class,
            "CITY",
            ROW))
        .thenReturn(
            new StarmapPlaceLinkDto(
                "CITY",
                ROW,
                "Lorville",
                "Stanton",
                OBJECT,
                null,
                "Stanton1_Lorville",
                true,
                PLACE,
                "Lorville Lager",
                new StarmapObjectRefDto(OBJECT, GUID, "Stanton1_Lorville", "Lorville", null)));
    when(backendApiClient.put(
            link,
            new StarmapLinkRequest("RELEASE", null, null, OBJECT, true, null, null, null, null),
            StarmapPlaceLinkDto.class,
            "CITY",
            ROW))
        .thenThrow(new BackendServiceException("changed", null, 409));

    mockMvc
        .perform(
            post("/admin/starmap/places/CITY/" + ROW + "/link")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"action\":\"SET\",\"starmapObjectId\":\""
                        + OBJECT
                        + "\",\"starmapObjectGuid\":\""
                        + GUID
                        + "\",\"expectedStarmapObjectId\":null,\"expectedManual\":false,"
                        + "\"expectedStoragePlaceId\":\""
                        + PLACE
                        + "\",\"expectedStoragePlaceGuid\":\""
                        + PLACE_GUID
                        + "\",\"storagePlaceChange\":\"LEAVE\",\"joinsStoragePlace\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.storagePlaceObject.name").value("Lorville"))
        .andExpect(jsonPath("$.manual").value(true))
        .andExpect(jsonPath("$.starmapObjectClassName").value("Stanton1_Lorville"));
    mockMvc
        .perform(
            post("/admin/starmap/places/CITY/" + ROW + "/link")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"action\":\"RELEASE\",\"expectedStarmapObjectId\":\""
                        + OBJECT
                        + "\",\"expectedManual\":true}"))
        .andExpect(status().isConflict());
    verify(backendApiClient).evict(CacheDomain.LOCATION, CacheDomain.STARMAP);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theProposalList_relaysItsPage() throws Exception {
    StarmapStorageProposalDto restStop =
        new StarmapStorageProposalDto(
            OBJECT,
            GUID,
            "RestStop_Daymar",
            "Outpost",
            "Stanton",
            "Rest Stop",
            "Rastplatz",
            true,
            new StarmapStorageDto(2, true, true, false),
            List.of(new StarmapUexPlaceDto("CITY", ROW, "Rest Stop City", "Stanton")),
            List.of(new StarmapObjectRefDto(ROW, PLACE_GUID, "Apron_Daymar", "Apron", null)));
    when(backendApiClient.get(
            eq(BASE + "/storage-proposals" + PAGING), anyTypeRef(), eq(1), eq(25)))
        .thenReturn(page(List.of(restStop), 1));

    mockMvc
        .perform(get("/admin/starmap/storage-proposals").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].className").value("RestStop_Daymar"))
        .andExpect(jsonPath("$.content[0].hiddenInStarmap").value(true))
        .andExpect(jsonPath("$.content[0].storage.slots").value(2))
        .andExpect(jsonPath("$.content[0].uexPlaces[0].name").value("Rest Stop City"))
        .andExpect(jsonPath("$.content[0].sharedBy[0].name").value("Apron"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theWaitingList_relaysItsPage() throws Exception {
    when(backendApiClient.get(eq(BASE + "/waiting-places" + PAGING), anyTypeRef(), eq(1), eq(25)))
        .thenReturn(
            page(List.of(new StarmapUexPlaceDto("CITY", ROW, "Rest Stop City", "Stanton")), 1));

    mockMvc
        .perform(get("/admin/starmap/waiting-places").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].kind").value("CITY"))
        .andExpect(jsonPath("$.content[0].name").value("Rest Stop City"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aDismissal_isNoContent_andASettledProposalIsAConflict() throws Exception {
    String dismissal = BASE + "/storage-proposals/{id}/dismissal";
    StarmapProposalDismissalRequest seen = new StarmapProposalDismissalRequest(GUID);
    when(backendApiClient.post(dismissal, seen, Void.class, ROW))
        .thenThrow(new BackendServiceException("settled", null, 409));

    mockMvc
        .perform(
            post("/admin/starmap/storage-proposals/" + OBJECT + "/dismissal")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(DISMISSAL_BODY))
        .andExpect(status().isNoContent());
    verify(backendApiClient).post(dismissal, seen, Void.class, OBJECT);
    mockMvc
        .perform(
            post("/admin/starmap/storage-proposals/" + ROW + "/dismissal")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(DISMISSAL_BODY))
        .andExpect(status().isConflict());
  }
}
