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

package de.greluc.krt.profit.basetool.frontend.refinery.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.RefiningMethodDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionListDto;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryImportDraftDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderCountsDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderCreateRequest;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderStoreDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefinerySettingsDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryYieldBonusDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Typed backend client of the refinery domain: the order list, detail and mutations, the extract
 * import, the location yields, and the catalogues, missions, memberships and settings the refinery
 * forms offer, over {@link BackendApiClient} (plan §5.9, ADR-0032).
 */
@Service
@RequiredArgsConstructor
public class RefineryBackendClient {

  private static final ParameterizedTypeReference<PageResponse<RefineryOrderListDto>>
      REFINERY_ORDER_LIST_PAGE = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<Map<String, RefineryYieldBonusDto>>
      YIELD_BONUS_MAP = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<MaterialDto>> MATERIAL_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<RefiningMethodDto>>
      REFINING_METHOD_PAGE = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<LocationDto>> LOCATION_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<LocationDto>> LOCATION_LIST =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<MissionListDto>> MISSION_LIST_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<OrgUnitMembershipOptionDto>>
      ORG_UNIT_MEMBERSHIP_OPTION_LIST = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<JobOrderReferenceDto>>
      JOB_ORDER_REFERENCE_LIST = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<LocationReferenceDto>>
      LOCATION_REFERENCE_LIST = new ParameterizedTypeReference<>() {};

  /**
   * The filter and order of a refinery-order list read (REQ-REFINERY-019, REQ-REFINERY-031).
   *
   * @param statuses the statuses to include
   * @param ready whether only orders whose end has passed or is unknown are listed
   * @param query the search text sent as {@code q}, or {@code null}
   * @param locationId the storage place the orders are at, or {@code null} for every place
   * @param sort the backend {@code sort} value
   */
  public record OrderQuery(
      @NotNull List<String> statuses,
      boolean ready,
      @Nullable String query,
      @Nullable UUID locationId,
      @NotNull String sort) {}

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads every segment total within the caller's refinery scope.
   *
   * @param onlyMine whether to include only the caller's orders
   * @param locationId the storage place the orders are at, or {@code null} for every place
   *     (REQ-REFINERY-031)
   * @return the totals, or null when the backend sent no body
   */
  public @Nullable RefineryOrderCountsDto orderCounts(boolean onlyMine, @Nullable UUID locationId) {
    String uri = "/api/v1/refinery-orders/counts?onlyMine={onlyMine}";
    return locationId == null
        ? backendApiClient.get(uri, RefineryOrderCountsDto.class, onlyMine)
        : backendApiClient.get(
            uri + "&locationId={locationId}", RefineryOrderCountsDto.class, onlyMine, locationId);
  }

  /**
   * Reads the storage places of the orders within the caller's refinery scope (REQ-REFINERY-031).
   *
   * @param onlyMine whether only the caller's orders count
   * @return each place once, by name
   */
  @NotNull
  public List<LocationReferenceDto> orderLocations(boolean onlyMine) {
    List<LocationReferenceDto> places =
        backendApiClient.get(
            "/api/v1/refinery-orders/locations?onlyMine={onlyMine}",
            LOCATION_REFERENCE_LIST,
            onlyMine);
    return places != null ? places : List.of();
  }

  /**
   * Reads one page of refinery orders (REQ-REFINERY-019).
   *
   * @param mine whether the caller's own orders are listed instead of every order in scope
   * @param query the filter and order
   * @param page the zero-based page index
   * @param size the page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<RefineryOrderListDto> orderPage(
      boolean mine, @NotNull OrderQuery query, int page, int size) {
    List<Object> variables = new ArrayList<>(List.of(page, size));
    UriComponentsBuilder builder =
        UriComponentsBuilder.fromPath(
                mine ? "/api/v1/refinery-orders/my-orders" : "/api/v1/refinery-orders/all")
            .queryParam("page", "{page}")
            .queryParam("size", "{size}")
            .queryParam("sort", query.sort())
            .queryParam("status", String.join(",", query.statuses()));
    if (query.ready()) {
      builder.queryParam("ready", true);
    }
    if (query.query() != null) {
      builder.queryParam("q", "{q}");
      variables.add(query.query());
    }
    if (query.locationId() != null) {
      builder.queryParam("locationId", "{locationId}");
      variables.add(query.locationId());
    }
    return backendApiClient.get(
        builder.encode().build().toUriString(), REFINERY_ORDER_LIST_PAGE, variables.toArray());
  }

  /**
   * Reads one refinery order with its goods.
   *
   * @param id the order
   * @return the order, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefineryOrderDto order(@NotNull UUID id) {
    return backendApiClient.get("/api/v1/refinery-orders/{id}", RefineryOrderDto.class, id);
  }

  /**
   * Matches an uploaded {@code RefineryExtract} into an unsaved order draft; persists nothing.
   *
   * @param extract the parsed extract, a JSON object
   * @return the draft, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefineryImportDraftDto importExtract(@NotNull JsonNode extract) {
    return backendApiClient.post(
        "/api/v1/refinery-orders/import-extract", extract, RefineryImportDraftDto.class);
  }

  /**
   * Stores a new refinery order owned by the caller.
   *
   * @param order the order
   * @return the stored order, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefineryOrderDto create(@NotNull RefineryOrderCreateRequest order) {
    return backendApiClient.post("/api/v1/refinery-orders", order, RefineryOrderDto.class);
  }

  /**
   * Stores a new refinery order on behalf of another member, through the per-target path a
   * logistician is admitted on.
   *
   * @param ownerId the member who will own the order
   * @param order the order
   * @return the stored order, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefineryOrderDto createFor(
      @NotNull UUID ownerId, @NotNull RefineryOrderCreateRequest order) {
    return backendApiClient.post(
        "/api/v1/refinery-orders/users/{userId}", order, RefineryOrderDto.class, ownerId);
  }

  /**
   * Saves an edit of a refinery order, carrying its optimistic-lock version.
   *
   * @param id the order
   * @param order the edited order
   * @return the stored order, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefineryOrderDto update(@NotNull UUID id, @NotNull RefineryOrderUpdateRequest order) {
    return backendApiClient.put("/api/v1/refinery-orders/{id}", order, RefineryOrderDto.class, id);
  }

  /**
   * Cancels a refinery order.
   *
   * @param id the order
   */
  public void cancel(@NotNull UUID id) {
    backendApiClient.delete("/api/v1/refinery-orders/{id}", Void.class, id);
  }

  /**
   * Completes a refinery order by storing its output in the Lager.
   *
   * @param id the order
   * @param store the rows to book in
   */
  public void store(@NotNull UUID id, @NotNull RefineryOrderStoreDto store) {
    backendApiClient.post("/api/v1/refinery-orders/{id}/store", store, Void.class, id);
  }

  /**
   * Reads the UEX yield bonus per material of a refinery location, with its 7- and 30-day averages.
   *
   * @param locationId the refinery location
   * @return the yield bonus by material id, or {@code null} when the backend sent no body
   */
  @Nullable
  public Map<String, RefineryYieldBonusDto> yields(@NotNull UUID locationId) {
    return backendApiClient.get(
        "/api/v1/locations/{id}/refinery-yields", YIELD_BONUS_MAP, locationId);
  }

  /**
   * Reads the cached, complete material catalogue.
   *
   * @return the materials, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<MaterialDto> materials() {
    return backendApiClient.getCached(CachedCatalog.MATERIALS, MATERIAL_PAGE);
  }

  /**
   * Reads the cached, complete refining-method catalogue.
   *
   * @return the methods, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<RefiningMethodDto> refiningMethods() {
    return backendApiClient.getCached(CachedCatalog.REFINING_METHODS, REFINING_METHOD_PAGE);
  }

  /**
   * Reads the cached, complete location catalogue.
   *
   * @return the locations, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<LocationDto> allLocations() {
    return backendApiClient.getCached(CachedCatalog.LOCATIONS, LOCATION_PAGE);
  }

  /**
   * Reads the cached list of selectable refinery locations.
   *
   * @return the refinery locations, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<LocationDto> refineryLocations() {
    return backendApiClient.getCached(CachedCatalog.LOCATIONS_REFINERIES, LOCATION_LIST);
  }

  /**
   * Reads up to 1000 missions, newest planned start first, for the mission dropdowns.
   *
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<MissionListDto> missions() {
    return backendApiClient.get(
        "/api/v1/missions?size=1000&sort=plannedStartTime,desc", MISSION_LIST_PAGE);
  }

  /**
   * Reads the org units the caller may pick as an order's owner.
   *
   * @return the options, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<OrgUnitMembershipOptionDto> pickableOrgUnits() {
    return backendApiClient.get("/api/v1/org-units/me/pickable", ORG_UNIT_MEMBERSHIP_OPTION_LIST);
  }

  /**
   * Reads a member's direct org-unit memberships of all four kinds as picker options, the same set
   * the backend counts when it stamps a new order (REQ-ORG-023).
   *
   * @param userId the member
   * @return the options, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<OrgUnitMembershipOptionDto> memberships(@NotNull UUID userId) {
    return backendApiClient.get(
        "/api/v1/org-units/members/{id}/memberships?allKinds=true&ownerPicker=true",
        ORG_UNIT_MEMBERSHIP_OPTION_LIST,
        userId);
  }

  /**
   * Reads one member's profile.
   *
   * @param id the member
   * @return the profile, or {@code null} when the backend sent no body
   */
  @Nullable
  public UserDto user(@NotNull UUID id) {
    return backendApiClient.get("/api/v1/users/{id}", UserDto.class, id);
  }

  /**
   * Reads the caller's own profile.
   *
   * @return the profile, or {@code null} when the backend sent no body
   */
  @Nullable
  public UserDto currentUser() {
    return backendApiClient.get("/api/v1/users/me", UserDto.class);
  }

  /**
   * Reads the active job orders the caller may see, for the store dialog (REQ-ORDERS-018).
   *
   * @return the orders, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<JobOrderReferenceDto> activeJobOrders() {
    return backendApiClient.get("/api/v1/orders/lookup", JOB_ORDER_REFERENCE_LIST);
  }

  /**
   * Reads the typed refinery settings.
   *
   * @return the settings, or {@code null} when the backend sent no body
   */
  @Nullable
  public RefinerySettingsDto settings() {
    return backendApiClient.get("/api/v1/refinery-orders/settings", RefinerySettingsDto.class);
  }
}
