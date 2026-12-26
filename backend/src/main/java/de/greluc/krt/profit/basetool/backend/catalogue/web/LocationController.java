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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LocationService;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST surface for the location reference table, including a {@code /lookup} projection for
 * typeaheads and a {@code /refineries} list for the refinery-order form. Mutations are ADMIN-only.
 *
 * <p>The class-level {@code isAuthenticated()} gate is the floor for every endpoint; a method-level
 * gate takes precedence (REQ-SEC-052).
 */
@RestController
@RequestMapping("/api/v1/locations")
@RequiredArgsConstructor
@Transactional
@PreAuthorize("isAuthenticated()")
public class LocationController {

  private final LocationService locationService;
  private final LocationMapper locationMapper;

  /**
   * Paged list with {@code includeHidden} for the admin view; a non-blank {@code query} narrows it
   * to the locations whose name contains it case-insensitively.
   *
   * @param page zero-based page index
   * @param size page size, clamped to the default ceiling
   * @param sort sort terms over {@code name} and {@code id}
   * @param includeHidden true to include hidden entries
   * @param query optional name fragment
   * @return paged location DTOs
   */
  @GetMapping
  public PageResponse<LocationDto> getAllLocations(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort,
      @RequestParam(required = false, defaultValue = "false") boolean includeHidden,
      @RequestParam(required = false) String query) {
    Pageable pageable =
        PaginationUtil.createPageRequest(page, size, sort, Set.of("name", "id"), "name");
    String search = StringNormalization.trimToNull(query);
    return PageResponse.of(
        search == null
            ? locationService.getAllLocations(pageable, includeHidden)
            : locationService.searchLocations(search, includeHidden, pageable));
  }

  /**
   * Lightweight projection for typeaheads — only id and name. Deliberately complete: a silent bound
   * would make locations beyond it unreachable for consumers of the full list. Pickers that must
   * stay payload-bounded use {@link #searchLocations(String, Integer, Integer, String)}.
   *
   * @return all non-hidden locations as reference DTOs
   */
  @GetMapping("/lookup")
  public List<LocationReferenceDto> lookupLocations() {
    return locationService.findAllReference();
  }

  /**
   * Pages non-hidden locations whose name contains {@code search}, case-insensitively, for the
   * location pickers (REQ-FE-016).
   *
   * @param search optional name fragment; {@code null}/blank returns the unfiltered first page
   * @param page zero-based page index (defaulted by {@link PaginationUtil})
   * @param size page size (clamped by {@link PaginationUtil})
   * @param sort whitelisted sort ({@code name} or {@code id}), default name ascending
   * @return one page of matching non-hidden locations
   */
  @GetMapping("/search")
  public PageResponse<LocationReferenceDto> searchLocations(
      @RequestParam(required = false) String search,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort) {
    Pageable pageable =
        PaginationUtil.createPageRequest(page, size, sort, Set.of("name", "id"), "name");
    return PageResponse.of(locationService.searchReference(search, pageable));
  }

  /**
   * Returns the location DTO.
   *
   * @param id location id
   * @return the location DTO
   */
  @GetMapping("/{id}")
  public LocationDto getLocation(@PathVariable @NotNull UUID id) {
    return locationService.getLocation(id);
  }

  /**
   * Only the locations that host a refinery — used by the refinery-order create form.
   *
   * @return refinery-hosting locations
   */
  @GetMapping("/refineries")
  @PreAuthorize("isAuthenticated()")
  public List<LocationDto> getRefineryLocations() {
    return locationService.getRefineryLocations();
  }

  /**
   * Lists the admin-curated home locations (non-hidden), ordered by name descending — backs the
   * hangar bulk "set home location" picker.
   *
   * @return curated home locations as DTOs, name descending
   */
  @Operation(
      summary = "Curated home locations",
      description =
          "Lists the locations flagged as home locations and not hidden (name descending) as"
              + " the source for the hangar bulk button.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "List of home locations"),
    @ApiResponse(responseCode = "401", description = "Not authenticated")
  })
  @GetMapping("/home-locations")
  @PreAuthorize("isAuthenticated()")
  public List<LocationDto> getHomeLocations() {
    return locationService.getHomeLocations();
  }

  /**
   * Creates a storage place on the starmap object the request names (REQ-P4K-036).
   *
   * @param request the place and the object the admin saw
   * @return the persisted DTO
   */
  @Operation(summary = "Create a storage place on a starmap object.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The storage place."),
    @ApiResponse(
        responseCode = "400",
        description = "The object is neither visible nor carries an open proposal."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No object with the given id."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The name is taken (`DUPLICATE_ENTITY`), the object carries a storage place, or its id"
                + " stands for another object of the game since it was read.")
  })
  @PostMapping
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public LocationDto createLocation(
      @RequestBody @Valid @NotNull StoragePlaceCreateRequest request) {
    return locationMapper.toDto(locationService.createLocation(request));
  }

  /**
   * Updates an existing location.
   *
   * @param id location id
   * @param location update payload (carries the expected version)
   * @return the persisted DTO
   */
  @PutMapping("/{id}")
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public LocationDto updateLocation(
      @PathVariable @NotNull UUID id, @RequestBody @Valid @NotNull LocationDto location) {
    return locationMapper.toDto(locationService.updateLocation(id, location));
  }

  /**
   * Deletes a location. Rejected with {@link
   * de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException} when any ship or refinery
   * order still references it.
   *
   * @param id location id
   */
  @DeleteMapping("/{id}")
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public void deleteLocation(@PathVariable @NotNull UUID id) {
    locationService.deleteLocation(id);
  }
}
