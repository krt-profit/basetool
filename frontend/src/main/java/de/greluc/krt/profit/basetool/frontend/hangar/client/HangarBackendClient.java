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

package de.greluc.krt.profit.basetool.frontend.hangar.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.FleetviewImportResponseDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarEntryKind;
import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarImportChoicesDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibility;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SetHomeLocationRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipListQuery;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipTypeLoanersDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronConceptShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Typed backend client of the hangar domain: the own ships and the org-unit overview
 * (REQ-HANGAR-001/002), the ship writes, the home-location bulk action, the ship-export import and
 * the delete-all, over {@link BackendApiClient} (plan §5.9, ADR-0032).
 */
@Service
@RequiredArgsConstructor
public class HangarBackendClient {

  /** The backend's ship collection, which also clears the caller's hangar. */
  private static final String SHIPS = "/api/v1/hangar/ships";

  /** The ship-export import path, whose format the backend detects. */
  private static final String IMPORT_SHIPS = "/api/v1/hangar/import/ships";

  /** A member's ship collection on the admin path, keyed by the member's id. */
  private static final String MEMBER_SHIPS = "/api/v1/hangar/admin/users/{userId}/ships";

  /** One ship of a member on the admin path, keyed by the member's and the ship's id. */
  private static final String MEMBER_SHIP = "/api/v1/hangar/admin/users/{userId}/ships/{shipId}";

  private static final ParameterizedTypeReference<PageResponse<ShipDto>> SHIP_PAGE =
      new ParameterizedTypeReference<PageResponse<ShipDto>>() {};

  private static final ParameterizedTypeReference<PageResponse<SquadronShipOverviewDto>>
      OVERVIEW_PAGE = new ParameterizedTypeReference<PageResponse<SquadronShipOverviewDto>>() {};

  private static final ParameterizedTypeReference<List<SquadronConceptShipDto>> CONCEPT_SHIP_LIST =
      new ParameterizedTypeReference<List<SquadronConceptShipDto>>() {};

  private static final ParameterizedTypeReference<List<ShipTypeLoanersDto>> LOANER_GRANTS =
      new ParameterizedTypeReference<List<ShipTypeLoanersDto>>() {};

  private static final ParameterizedTypeReference<List<LocationDto>> LOCATION_LIST =
      new ParameterizedTypeReference<List<LocationDto>>() {};

  private static final ParameterizedTypeReference<List<LocationReferenceDto>>
      LOCATION_REFERENCE_LIST = new ParameterizedTypeReference<List<LocationReferenceDto>>() {};

  private static final ParameterizedTypeReference<List<OrgUnitMembershipOptionDto>>
      MEMBERSHIP_OPTION_LIST =
          new ParameterizedTypeReference<List<OrgUnitMembershipOptionDto>>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads one page of the caller's ships and loaners under the query's fitted state, origin, kind
   * of entry, hide marks, storage place and search term (REQ-HANGAR-002, REQ-HANGAR-017,
   * REQ-HANGAR-042, REQ-HANGAR-044, REQ-HANGAR-045).
   *
   * @param page zero-based page index
   * @param size page size
   * @param query the filters; a {@code null} one does not filter
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<ShipDto> myShips(int page, int size, @NotNull ShipListQuery query) {
    UriComponentsBuilder uri =
        UriComponentsBuilder.fromPath("/api/v1/hangar/my-ships")
            .queryParam("page", page)
            .queryParam("size", size);
    if (query.fitted() != null) {
      uri.queryParam("fitted", query.fitted());
    }
    if (query.origin() != null) {
      uri.queryParam("origin", query.origin().name());
    }
    addKindAndVisibility(uri, query.kind(), query.visibility());
    if (query.locationId() != null) {
      uri.queryParam("locationId", query.locationId());
    }
    return withSearch(uri, query.search(), SHIP_PAGE);
  }

  /**
   * Reads the storage places the caller's ships and loaners lie at (REQ-HANGAR-045).
   *
   * @param visibility which entries the hide marks let through, or {@code null} for the own ships
   *     and the shown loaners
   * @return each place once, by name
   */
  @NotNull
  public List<LocationReferenceDto> myShipLocations(@Nullable LoanerVisibility visibility) {
    UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/api/v1/hangar/my-ships/locations");
    addKindAndVisibility(uri, null, visibility);
    List<LocationReferenceDto> places =
        backendApiClient.get(uri.toUriString(), LOCATION_REFERENCE_LIST);
    return places != null ? places : List.of();
  }

  /**
   * Adds the kind and the hide-mark filter of a hangar read to its query string, each only when it
   * filters.
   *
   * @param uri the read's URI under construction
   * @param kind the kind of entry to list, or {@code null} for the own ships and the loaners
   * @param visibility which entries the hide marks let through, or {@code null} for the own ships
   *     and the shown loaners
   */
  private static void addKindAndVisibility(
      @NotNull UriComponentsBuilder uri,
      @Nullable HangarEntryKind kind,
      @Nullable LoanerVisibility visibility) {
    if (kind != null) {
      uri.queryParam("kind", kind.name());
    }
    if (visibility != null) {
      uri.queryParam("visibility", visibility.name());
    }
  }

  /**
   * Hides or shows one of the caller's loaners (REQ-HANGAR-044).
   *
   * @param loanerId the loaner
   * @param request whether to hide or show it
   * @return the loaner after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto setLoanerVisibility(
      @NotNull UUID loanerId, @NotNull LoanerVisibilityRequestDto request) {
    return backendApiClient.put(
        "/api/v1/hangar/loaners/{id}/visibility", request, ShipDto.class, loanerId);
  }

  /**
   * Hides or shows the loaners of a selection of the caller's hangar entries (REQ-HANGAR-044).
   *
   * @param request the selected entries and whether to hide or show their loaners
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerBulkVisibilityResultDto bulkSetLoanerVisibility(
      @NotNull LoanerBulkVisibilityRequestDto request) {
    return backendApiClient.post(
        "/api/v1/hangar/loaners/bulk-visibility", request, LoanerBulkVisibilityResultDto.class);
  }

  /**
   * Hides or shows a member's loaner on an admin's behalf (REQ-HANGAR-008, REQ-HANGAR-044).
   *
   * @param memberId the loaner's holder
   * @param loanerId the loaner
   * @param request whether to hide or show it
   * @return the loaner after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto setMemberLoanerVisibility(
      @NotNull UUID memberId, @NotNull UUID loanerId, @NotNull LoanerVisibilityRequestDto request) {
    return backendApiClient.put(
        "/api/v1/hangar/admin/users/{userId}/loaners/{loanerId}/visibility",
        request,
        ShipDto.class,
        memberId,
        loanerId);
  }

  /**
   * Hides or shows the loaners of a selection of a member's hangar entries on an admin's behalf
   * (REQ-HANGAR-008, REQ-HANGAR-044).
   *
   * @param memberId the entries' holder
   * @param request the selected entries and whether to hide or show their loaners
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerBulkVisibilityResultDto bulkSetMemberLoanerVisibility(
      @NotNull UUID memberId, @NotNull LoanerBulkVisibilityRequestDto request) {
    return backendApiClient.post(
        "/api/v1/hangar/admin/users/{userId}/loaners/bulk-visibility",
        request,
        LoanerBulkVisibilityResultDto.class,
        memberId);
  }

  /**
   * Changes the location and the fitted mark of one of the caller's loaners (REQ-HANGAR-042).
   *
   * @param loanerId the loaner
   * @param request the new location and fitted mark and the last-seen version
   * @return the loaner after the edit, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto updateLoaner(@NotNull UUID loanerId, @NotNull LoanerRequestDto request) {
    return backendApiClient.put("/api/v1/hangar/loaners/{id}", request, ShipDto.class, loanerId);
  }

  /**
   * Changes the location and the fitted mark of a member's loaner on an admin's behalf
   * (REQ-HANGAR-008, REQ-HANGAR-042).
   *
   * @param memberId the loaner's holder
   * @param loanerId the loaner
   * @param request the new location and fitted mark and the last-seen version
   * @return the loaner after the edit, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto updateMemberLoaner(
      @NotNull UUID memberId, @NotNull UUID loanerId, @NotNull LoanerRequestDto request) {
    return backendApiClient.put(
        "/api/v1/hangar/admin/users/{userId}/loaners/{loanerId}",
        request,
        ShipDto.class,
        memberId,
        loanerId);
  }

  /**
   * Reads the loaners each concept ship type grants, for the hint of the ship dialogs
   * (REQ-HANGAR-042).
   *
   * @return one entry per concept ship type that grants a loaner, or {@code null} when the backend
   *     sent no body
   */
  @Nullable
  public List<ShipTypeLoanersDto> loanerGrants() {
    return backendApiClient.get("/api/v1/hangar/loaner-grants", LOANER_GRANTS);
  }

  /**
   * Reads one page of the ship counts per type in the caller's org-unit scope (REQ-HANGAR-001).
   *
   * @param page zero-based page index
   * @param size page size
   * @param search the ship-type/manufacturer search term, or {@code null}/blank for none
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<SquadronShipOverviewDto> squadronOverview(
      int page, int size, @Nullable String search) {
    UriComponentsBuilder uri =
        UriComponentsBuilder.fromPath("/api/v1/hangar/squadron-overview")
            .queryParam("page", page)
            .queryParam("size", size);
    return withSearch(uri, search, OVERVIEW_PAGE);
  }

  /**
   * Reads the held concept ships per type in the caller's org-unit scope, the overview's box „Nicht
   * flugbereit" (REQ-HANGAR-001); the box is not paged.
   *
   * @param search the ship-type/manufacturer search term, or {@code null}/blank for none
   * @return the rows, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<SquadronConceptShipDto> squadronConceptShips(@Nullable String search) {
    return withSearch(
        UriComponentsBuilder.fromPath("/api/v1/hangar/squadron-concept-ships"),
        search,
        CONCEPT_SHIP_LIST);
  }

  /**
   * Reads the curated home locations, ordered by the backend, from the catalogue cache.
   *
   * @return the home locations, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<LocationDto> homeLocations() {
    return backendApiClient.getCached(CachedCatalog.LOCATIONS_HOME, LOCATION_LIST);
  }

  /**
   * Lists the org units the caller may pick as a ship's owner.
   *
   * @return the options, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<OrgUnitMembershipOptionDto> pickableOrgUnits() {
    return backendApiClient.get("/api/v1/org-units/me/pickable", MEMBERSHIP_OPTION_LIST);
  }

  /**
   * Lists the org units the caller is a direct member of, all four kinds: the targets of a ship's
   * org-unit change (REQ-HANGAR-009).
   *
   * @return the options, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<OrgUnitMembershipOptionDto> directOrgUnits() {
    return backendApiClient.get(
        "/api/v1/org-units/me/memberships?allKinds=true&ownerPicker=true", MEMBERSHIP_OPTION_LIST);
  }

  /**
   * Changes the owning org unit of one of the caller's ships (REQ-HANGAR-009).
   *
   * @param id the ship
   * @param request the new org unit and the last-seen unit counter
   * @return the changed ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto changeShipOrgUnit(@NotNull UUID id, @NotNull ShipOrgUnitRequestDto request) {
    return backendApiClient.put("/api/v1/hangar/ships/{id}/org-unit", request, ShipDto.class, id);
  }

  /**
   * Changes the owning org unit of a selection of the caller's ships (REQ-HANGAR-010).
   *
   * @param request the selected ships and the new org unit
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipBulkOrgUnitResultDto bulkChangeShipOrgUnit(
      @NotNull ShipBulkOrgUnitRequestDto request) {
    return backendApiClient.post(
        "/api/v1/hangar/ships/bulk-org-unit", request, ShipBulkOrgUnitResultDto.class);
  }

  /**
   * Marks a selection of the caller's ships as pledged or bought in-game (REQ-HANGAR-018).
   *
   * @param request the selected ships and the origin
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipBulkOriginResultDto bulkChangeShipOrigin(@NotNull ShipBulkOriginRequestDto request) {
    return backendApiClient.post(
        "/api/v1/hangar/ships/bulk-origin", request, ShipBulkOriginResultDto.class);
  }

  /**
   * Adds a ship to the caller's hangar.
   *
   * @param request the new ship
   * @return the created ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto createShip(@NotNull ShipRequestDto request) {
    return backendApiClient.post(SHIPS, request, ShipDto.class);
  }

  /**
   * Updates a ship, carrying the optimistic-lock version in the request.
   *
   * @param id the ship
   * @param request the edited ship
   * @return the updated ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto updateShip(@NotNull UUID id, @NotNull ShipRequestDto request) {
    return backendApiClient.put("/api/v1/hangar/ships/{id}", request, ShipDto.class, id);
  }

  /**
   * Deletes a ship from the caller's hangar.
   *
   * @param id the ship
   */
  public void deleteShip(@NotNull UUID id) {
    backendApiClient.delete("/api/v1/hangar/ships/{id}", Void.class, id);
  }

  /**
   * Sets a curated home location on every ship the caller owns.
   *
   * @param request the chosen home location
   */
  public void setHomeLocation(@NotNull SetHomeLocationRequestDto request) {
    backendApiClient.post("/api/v1/hangar/ships/home-location", request, Void.class);
  }

  /**
   * Reads one page of a member's ships and loaners for the admin member hangar under the filter
   * „Alle · Schiffe · Loaner", the hide marks and the search term (REQ-HANGAR-011, REQ-HANGAR-042,
   * REQ-HANGAR-044).
   *
   * @param memberId the hangar's owner
   * @param page zero-based page index
   * @param size page size
   * @param kind the kind of entry to list, or {@code null} for the own ships and the loaners
   * @param visibility which entries the hide marks let through, or {@code null} for the own ships
   *     and the shown loaners
   * @param search the ship-type/manufacturer search term, or {@code null}/blank for none
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<ShipDto> memberShips(
      @NotNull UUID memberId,
      int page,
      int size,
      @Nullable HangarEntryKind kind,
      @Nullable LoanerVisibility visibility,
      @Nullable String search) {
    UriComponentsBuilder uri =
        UriComponentsBuilder.fromPath(MEMBER_SHIPS)
            .queryParam("page", page)
            .queryParam("size", size);
    addKindAndVisibility(uri, kind, visibility);
    return withSearch(uri, search, SHIP_PAGE, memberId);
  }

  /**
   * Reads the member whose hangar the admin member hangar shows.
   *
   * @param memberId the member
   * @return the member, or {@code null} when the backend sent no body
   */
  @Nullable
  public UserDto member(@NotNull UUID memberId) {
    return backendApiClient.get("/api/v1/users/{id}", UserDto.class, memberId);
  }

  /**
   * Lists every direct org-unit membership of a member as owner-picker options for a ship an admin
   * adds to that member's hangar.
   *
   * @param memberId the member
   * @return the options, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<OrgUnitMembershipOptionDto> memberOrgUnits(@NotNull UUID memberId) {
    return backendApiClient.get(
        "/api/v1/org-units/members/{id}/memberships?allKinds=true&ownerPicker=true",
        MEMBERSHIP_OPTION_LIST,
        memberId);
  }

  /**
   * Adds a ship to a member's hangar on an admin's behalf (REQ-HANGAR-008).
   *
   * @param memberId the hangar's owner
   * @param request the new ship
   * @return the created ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto createMemberShip(@NotNull UUID memberId, @NotNull ShipRequestDto request) {
    return backendApiClient.post(MEMBER_SHIPS, request, ShipDto.class, memberId);
  }

  /**
   * Updates a ship of a member's hangar on an admin's behalf, carrying the optimistic-lock version.
   *
   * @param memberId the hangar's owner
   * @param shipId the ship
   * @param request the edited ship
   * @return the updated ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto updateMemberShip(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull ShipRequestDto request) {
    return backendApiClient.put(MEMBER_SHIP, request, ShipDto.class, memberId, shipId);
  }

  /**
   * Deletes a ship of a member's hangar on an admin's behalf.
   *
   * @param memberId the hangar's owner
   * @param shipId the ship
   */
  public void deleteMemberShip(@NotNull UUID memberId, @NotNull UUID shipId) {
    backendApiClient.delete(MEMBER_SHIP, Void.class, memberId, shipId);
  }

  /**
   * Changes the owning org unit of a member's ship on an admin's behalf (REQ-HANGAR-012).
   *
   * @param memberId the ship's owner
   * @param shipId the ship
   * @param request the new org unit and the last-seen unit counter
   * @return the changed ship, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipDto changeMemberShipOrgUnit(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull ShipOrgUnitRequestDto request) {
    return backendApiClient.put(
        MEMBER_SHIP + "/org-unit", request, ShipDto.class, memberId, shipId);
  }

  /**
   * Changes the owning org unit of a selection of a member's ships on an admin's behalf
   * (REQ-HANGAR-012).
   *
   * @param memberId the ships' owner
   * @param request the selected ships and the new org unit
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipBulkOrgUnitResultDto bulkChangeMemberShipOrgUnit(
      @NotNull UUID memberId, @NotNull ShipBulkOrgUnitRequestDto request) {
    return backendApiClient.post(
        MEMBER_SHIPS + "/bulk-org-unit", request, ShipBulkOrgUnitResultDto.class, memberId);
  }

  /**
   * Marks a selection of a member's ships as pledged or bought in-game on an admin's behalf
   * (REQ-HANGAR-018).
   *
   * @param memberId the ships' owner
   * @param request the selected ships and the origin
   * @return the changed and skipped counts, or {@code null} when the backend sent no body
   */
  @Nullable
  public ShipBulkOriginResultDto bulkChangeMemberShipOrigin(
      @NotNull UUID memberId, @NotNull ShipBulkOriginRequestDto request) {
    return backendApiClient.post(
        MEMBER_SHIPS + "/bulk-origin", request, ShipBulkOriginResultDto.class, memberId);
  }

  /**
   * Imports a third-party ship export, whose format the backend detects.
   *
   * @param upload the uploaded file, streamed as the {@code file} part
   * @param choices the member's choices for ambiguous names and possible loaners, sent as the JSON
   *     {@code choices} part, or {@code null} on a first import (REQ-HANGAR-015, REQ-HANGAR-019)
   * @return the import result, or {@code null} when the backend sent no body
   */
  @Nullable
  public FleetviewImportResponseDto importShips(
      @NotNull Resource upload, @Nullable HangarImportChoicesDto choices) {
    MultipartBodyBuilder builder = new MultipartBodyBuilder();
    builder.part("file", upload).contentType(MediaType.APPLICATION_OCTET_STREAM);
    if (choices != null) {
      builder.part("choices", choices).contentType(MediaType.APPLICATION_JSON);
    }
    return backendApiClient.execute(
        HttpMethod.POST,
        IMPORT_SHIPS,
        webClient ->
            webClient
                .post()
                .uri(IMPORT_SHIPS)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build())),
        spec -> spec.bodyToMono(FleetviewImportResponseDto.class));
  }

  /** Deletes every ship of the caller's hangar. */
  public void deleteAllShips() {
    backendApiClient.execute(
        HttpMethod.DELETE,
        SHIPS,
        webClient -> webClient.delete().uri(SHIPS),
        WebClient.ResponseSpec::toBodilessEntity);
  }

  /**
   * Sends a paged read, adding the search term to {@code uri} as a template variable so it is
   * encoded exactly once; a {@code null} or blank term is left out.
   *
   * @param uri the read's URI template, carrying only safe values and the path variables' names
   * @param search the search term, or {@code null}/blank for none
   * @param responseType the decoded page type
   * @param pathVariables the values of the template's path variables, in order
   * @param <T> the page type
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  private <T> T withSearch(
      @NotNull UriComponentsBuilder uri,
      @Nullable String search,
      @NotNull ParameterizedTypeReference<T> responseType,
      @NotNull Object... pathVariables) {
    List<Object> variables = new ArrayList<>(Arrays.asList(pathVariables));
    if (search != null && !search.isBlank()) {
      uri.queryParam("search", "{search}");
      variables.add(search);
    }
    String template = uri.build().toUriString();
    return variables.isEmpty()
        ? backendApiClient.get(template, responseType)
        : backendApiClient.get(template, responseType, variables.toArray());
  }
}
