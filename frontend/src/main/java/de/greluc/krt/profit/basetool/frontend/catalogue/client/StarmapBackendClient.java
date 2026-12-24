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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapLinkRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapObjectAdminDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapPlaceLinkDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapProposalDismissalRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapStorageProposalDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapSurfaceTypeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapUexPlaceDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StarmapVisibilityRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the admin starmap (REQ-P4K-034…038, REQ-P4K-086): the starmap objects and
 * their visibility, the links of the UEX location rows, the storage-place proposals, and a storage
 * place created on an object.
 */
@Service
@RequiredArgsConstructor
public class StarmapBackendClient {

  /** The admin starmap base path. */
  private static final String BASE = "/api/v1/catalog/admin/starmap";

  private static final ParameterizedTypeReference<PageResponse<StarmapObjectAdminDto>> OBJECT_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<StarmapPlaceLinkDto>> PLACE_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<StarmapStorageProposalDto>>
      PROPOSAL_PAGE = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<PageResponse<StarmapUexPlaceDto>> WAITING_PAGE =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Reads one page of the starmap objects ordered by class name; an absent filter is left out of
   * the query, so the backend reads it as "all".
   *
   * @param starSystem the star system folder, or {@code null}
   * @param type the P4K type, or {@code null}
   * @param query a fragment of the class name or either name, or {@code null}
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<StarmapObjectAdminDto> objects(
      @Nullable String starSystem,
      @Nullable String type,
      @Nullable String query,
      int page,
      int size) {
    QueryTemplate uri =
        new QueryTemplate(BASE + "/objects")
            .param("page", page)
            .param("size", size)
            .param("starSystem", starSystem)
            .param("type", type)
            .param("query", query);
    return backendApiClient.get(uri.template(), OBJECT_PAGE, uri.variables());
  }

  /**
   * Sets or clears an object's visibility override.
   *
   * @param id the object
   * @param request the override and the version the admin saw
   * @return the object after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapObjectAdminDto overrideVisibility(
      @NotNull UUID id, @NotNull StarmapVisibilityRequest request) {
    return backendApiClient.put(
        BASE + "/objects/{id}/visibility", request, StarmapObjectAdminDto.class, id);
  }

  /**
   * Sets or clears how the starmap draws a planet or moon (REQ-P4K-118).
   *
   * @param id the planet or moon
   * @param request the surface type and the version the admin saw
   * @return the object after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapObjectAdminDto changeSurfaceType(
      @NotNull UUID id, @NotNull StarmapSurfaceTypeRequest request) {
    return backendApiClient.put(
        BASE + "/objects/{id}/surface-type", request, StarmapObjectAdminDto.class, id);
  }

  /**
   * Reads one page of a UEX location table's rows with their links, ordered by name.
   *
   * @param kind the table, e.g. {@code CITY}
   * @param query a fragment of the row name, or {@code null}
   * @param unlinkedOnly whether only unlinked rows are listed
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<StarmapPlaceLinkDto> places(
      @NotNull String kind, @Nullable String query, boolean unlinkedOnly, int page, int size) {
    QueryTemplate uri =
        new QueryTemplate(BASE + "/places/{kind}", kind)
            .param("page", page)
            .param("size", size)
            .param("unlinkedOnly", unlinkedOnly)
            .param("query", query);
    return backendApiClient.get(uri.template(), PLACE_PAGE, uri.variables());
  }

  /**
   * Sets, clears or releases a row's link.
   *
   * @param kind the table
   * @param id the row
   * @param request the change and the link the admin saw
   * @return the row after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public StarmapPlaceLinkDto changeLink(
      @NotNull String kind, @NotNull UUID id, @NotNull StarmapLinkRequest request) {
    return backendApiClient.put(
        BASE + "/places/{kind}/{id}/link", request, StarmapPlaceLinkDto.class, kind, id);
  }

  /**
   * Reads one page of the open storage-place proposals, ordered by star system and name.
   *
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<StarmapStorageProposalDto> storageProposals(int page, int size) {
    QueryTemplate uri =
        new QueryTemplate(BASE + "/storage-proposals").param("page", page).param("size", size);
    return backendApiClient.get(uri.template(), PROPOSAL_PAGE, uri.variables());
  }

  /**
   * Dismisses a storage-place proposal for good.
   *
   * @param objectId the starmap object the proposal is on
   * @param request the object's GUID the admin saw
   */
  public void dismissStorageProposal(
      @NotNull UUID objectId, @NotNull StarmapProposalDismissalRequest request) {
    backendApiClient.post(
        BASE + "/storage-proposals/{id}/dismissal", request, Void.class, objectId);
  }

  /**
   * Reads one page of the live UEX cities and space stations that wait for a starmap object.
   *
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<StarmapUexPlaceDto> waitingPlaces(int page, int size) {
    QueryTemplate uri =
        new QueryTemplate(BASE + "/waiting-places").param("page", page).param("size", size);
    return backendApiClient.get(uri.template(), WAITING_PAGE, uri.variables());
  }

  /**
   * Creates a storage place on a starmap object (REQ-P4K-036).
   *
   * @param request the place and the object the admin saw
   * @return the created location, or {@code null} when the backend sent no body
   */
  @Nullable
  public LocationDto createStoragePlace(@NotNull StoragePlaceCreateRequest request) {
    return backendApiClient.post("/api/v1/locations", request, LocationDto.class);
  }
}
