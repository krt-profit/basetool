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

import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SeenStarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapAdminService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapLinkAction;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapLinkChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectAdminDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapPlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapPlaceLinkDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapStorageProposalDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapStorageProposals;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapUexPlaceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapVisibilityOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StoragePlaceChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StoragePlaceRelinker;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UnconfirmedUexPlaces;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalogue-curator starmap endpoints (REQ-P4K-034…038, ADR-0345, REQ-SEC-095).
 *
 * <ul>
 *   <li>{@code GET /objects} — the starmap objects with their visibility, filtered and paged.
 *   <li>{@code PUT /objects/{id}/visibility} — set or clear an object's visibility override.
 *   <li>{@code PUT /objects/{id}/surface-type} — set or clear how a planet or moon is drawn.
 *   <li>{@code GET /places/{kind}} — one UEX location table's rows with their links.
 *   <li>{@code PUT /places/{kind}/{id}/link} — set, clear or release a row's link by hand.
 *   <li>{@code GET /storage-proposals} — the open storage-place proposals (REQ-P4K-086).
 *   <li>{@code POST /storage-proposals/{id}/dismissal} — dismiss a proposal for good.
 *   <li>{@code GET /waiting-places} — the live UEX cities and stations that wait for one.
 * </ul>
 *
 * <p>A storage place on an object, a proposed one included, is created through {@code POST
 * /api/v1/locations}.
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/starmap")
@RequiredArgsConstructor
@PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
@Tag(
    name = "Admin – Starmap",
    description =
        "Administrator endpoints for the P4K starmap tree, its visibility and the links of the UEX"
            + " locations to it.")
@SecurityRequirement(name = "bearer-jwt")
public class AdminStarmapController {

  private final StarmapAdminService service;
  private final StarmapStorageProposals storageProposals;
  private final UnconfirmedUexPlaces unconfirmedUexPlaces;

  /**
   * An admin's visibility override.
   *
   * @param override the override, or {@code null} to let the rule decide
   * @param version the object version the admin saw
   */
  public record StarmapVisibilityRequest(
      @Nullable StarmapVisibilityOverride override, @NotNull Long version) {}

  /**
   * An admin's surface type of a planet or moon.
   *
   * @param surfaceType the surface type, or {@code null} for none
   * @param version the object version the admin saw
   */
  public record StarmapSurfaceTypeRequest(
      @Nullable SurfaceType surfaceType, @NotNull Long version) {}

  /**
   * An admin's change of a UEX location row's link, compare-and-set on the link the admin saw.
   *
   * @param action set, clear or release
   * @param starmapObjectId the object to link for {@code SET}, else ignored
   * @param starmapObjectGuid the P4K GUID of that object the admin saw, required with it
   * @param expectedStarmapObjectId the link the admin saw, or {@code null}
   * @param expectedManual the manual flag the admin saw
   * @param expectedStoragePlaceId the row's storage place, when {@code SET} names another object
   *     than the place's, else {@code null}
   * @param expectedStoragePlaceGuid the P4K GUID of the object that place stands for, as the admin
   *     saw it, required with it
   * @param storagePlaceChange what that place does, required with it
   * @param joinsStoragePlace whether the admin confirmed that the storage place of the linked
   *     object takes the row; {@code null} is no
   */
  public record StarmapLinkRequest(
      @NotNull StarmapLinkAction action,
      @Nullable UUID starmapObjectId,
      @Nullable UUID starmapObjectGuid,
      @Nullable UUID expectedStarmapObjectId,
      @NotNull Boolean expectedManual,
      @Nullable UUID expectedStoragePlaceId,
      @Nullable UUID expectedStoragePlaceGuid,
      @Nullable StoragePlaceChange storagePlaceChange,
      @Nullable Boolean joinsStoragePlace) {

    /**
     * Returns the object to link.
     *
     * @return the object as the admin saw it, or {@code null} when the request names none
     *     completely
     */
    @Nullable
    SeenStarmapObject picked() {
      return starmapObjectId == null || starmapObjectGuid == null
          ? null
          : new SeenStarmapObject(starmapObjectId, starmapObjectGuid);
    }

    /**
     * Returns the row's storage place the link concerns.
     *
     * @return the place with the object the admin saw it stand for, or {@code null} when the
     *     request names none
     * @throws BadRequestException when it names the place without the GUID or without saying what
     *     the place does
     */
    @Nullable
    SeenStarmapObject storagePlace() {
      if (expectedStoragePlaceId == null) {
        return null;
      }
      if (expectedStoragePlaceGuid == null || storagePlaceChange == null) {
        throw new BadRequestException(
            "A storage place names the P4K GUID it stands for and whether it moves.");
      }
      return new SeenStarmapObject(expectedStoragePlaceId, expectedStoragePlaceGuid);
    }
  }

  /**
   * An admin's dismissal of a storage-place proposal.
   *
   * @param starmapObjectGuid the P4K GUID of the proposal's object the admin saw
   */
  public record StarmapProposalDismissalRequest(@NotNull UUID starmapObjectGuid) {}

  /**
   * Pages the starmap objects.
   *
   * @param starSystem the star system folder, or all
   * @param type the type, or all
   * @param query a fragment of the class name or either name, or none
   * @param page zero-based page index
   * @param size page size
   * @param sort sort terms over {@code className}, {@code type} and {@code starSystem}
   * @return the page of objects
   */
  @GetMapping("/objects")
  @Operation(summary = "List the P4K starmap objects with their visibility.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The objects."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public PageResponse<StarmapObjectAdminDto> objects(
      @RequestParam(required = false) @Nullable String starSystem,
      @RequestParam(required = false) @Nullable String type,
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size,
      @RequestParam(required = false) @Nullable String sort) {
    return PageResponse.of(
        service.objects(
            starSystem,
            type,
            StringNormalization.trimToNull(query),
            PaginationUtil.createPageRequest(
                page, size, sort, Set.of("className", "type", "starSystem"), "className")));
  }

  /**
   * Sets or clears an object's visibility override.
   *
   * @param id the object
   * @param request the override and the version the admin saw
   * @return the object after the change
   */
  @PutMapping("/objects/{id}/visibility")
  @Operation(summary = "Set a starmap object visible or hidden, or back to the rule.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The object."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No object with the given id."),
    @ApiResponse(responseCode = "409", description = "The object changed since it was read.")
  })
  public StarmapObjectAdminDto overrideVisibility(
      @PathVariable("id") UUID id, @RequestBody @Valid StarmapVisibilityRequest request) {
    return service.overrideVisibility(id, request.override(), request.version());
  }

  /**
   * Sets or clears how the starmap draws a planet or moon (REQ-P4K-118).
   *
   * @param id the planet or moon
   * @param request the surface type and the version the admin saw
   * @return the object after the change
   */
  @PutMapping("/objects/{id}/surface-type")
  @Operation(summary = "Set or clear the surface type the starmap draws a planet or moon with.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The object."),
    @ApiResponse(responseCode = "400", description = "The object is no planet or moon."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No object with the given id."),
    @ApiResponse(responseCode = "409", description = "The object changed since it was read.")
  })
  public StarmapObjectAdminDto changeSurfaceType(
      @PathVariable("id") UUID id, @RequestBody @Valid StarmapSurfaceTypeRequest request) {
    return service.changeSurfaceType(id, request.surfaceType(), request.version());
  }

  /**
   * Pages the rows of one UEX location table with their links.
   *
   * @param kind the table
   * @param query a fragment of the row's name, or none
   * @param unlinkedOnly whether only unlinked rows are listed
   * @param page zero-based page index
   * @param size page size
   * @return the page of rows, ordered by name
   */
  @GetMapping("/places/{kind}")
  @Operation(summary = "List one UEX location table's rows with their starmap links.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The rows."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public PageResponse<StarmapPlaceLinkDto> places(
      @PathVariable("kind") StarmapPlaceKind kind,
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(required = false, defaultValue = "false") boolean unlinkedOnly,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    return PageResponse.of(
        service.places(
            kind, query, unlinkedOnly, PaginationUtil.createUnsortedPageRequest(page, size)));
  }

  /**
   * Sets, clears or releases a row's link by hand. A link that names the row's storage place moves
   * the place to the linked object or leaves it where it is (REQ-P4K-117).
   *
   * @param kind the table
   * @param id the row
   * @param request the change and the link the admin saw
   * @return the row after the change
   */
  @PutMapping("/places/{kind}/{id}/link")
  @Operation(summary = "Set, clear or release a UEX location's starmap link by hand.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The row."),
    @ApiResponse(
        responseCode = "400",
        description =
            "A link names no object, an object without its P4K GUID, or a storage place without"
                + " saying what it does."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No row or object with the given id."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The row's link or storage place changed since it was read, a named object's id stands"
                + " for another object of the game by now, the object to move the storage place to"
                + " carries one or left the game, the linked object's storage place would take the"
                + " row unconfirmed, or an import, a sync or another admin's change is running.")
  })
  public StarmapPlaceLinkDto changeLink(
      @PathVariable("kind") StarmapPlaceKind kind,
      @PathVariable("id") UUID id,
      @RequestBody @Valid StarmapLinkRequest request) {
    SeenStarmapObject picked = request.picked();
    SeenStarmapObject storagePlace = request.storagePlace();
    if (request.action() == StarmapLinkAction.SET
        && request.storagePlaceChange() == StoragePlaceChange.MOVE
        && picked != null
        && storagePlace != null) {
      return service.relinkStoragePlace(
          new StoragePlaceRelinker.Relink(
              kind,
              id,
              picked,
              storagePlace,
              request.expectedStarmapObjectId(),
              request.expectedManual()));
    }
    return service.changeLink(
        new StarmapLinkChange(
            kind,
            id,
            request.action(),
            picked,
            storagePlace,
            Boolean.TRUE.equals(request.joinsStoragePlace()),
            request.expectedStarmapObjectId(),
            request.expectedManual()));
  }

  /**
   * Pages the open storage-place proposals.
   *
   * @param page zero-based page index
   * @param size page size
   * @return the page of proposals, ordered by star system and name
   */
  @GetMapping("/storage-proposals")
  @Operation(summary = "List the storage places the game's player storage proposes.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The open proposals."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public PageResponse<StarmapStorageProposalDto> storageProposals(
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    return PageResponse.of(
        storageProposals.proposals(PaginationUtil.createUnsortedPageRequest(page, size)));
  }

  /**
   * Dismisses a storage-place proposal for good.
   *
   * @param id the starmap object the proposal is on
   * @param request the object's GUID the admin saw
   */
  @PostMapping("/storage-proposals/{id}/dismissal")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Dismiss a storage-place proposal for good.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The proposal is dismissed."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No object with the given id."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The proposal was dismissed, confirmed or withdrawn, or the id stands for another"
                + " object of the game, since it was read.")
  })
  public void dismissStorageProposal(
      @PathVariable("id") UUID id, @RequestBody @Valid StarmapProposalDismissalRequest request) {
    storageProposals.dismiss(new SeenStarmapObject(id, request.starmapObjectGuid()));
  }

  /**
   * Pages the live UEX cities and space stations that wait for a starmap object.
   *
   * @param page zero-based page index
   * @param size page size
   * @return the page of places, ordered by star system and name
   */
  @GetMapping("/waiting-places")
  @Operation(summary = "List the live UEX cities and stations that wait for a starmap object.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The waiting places."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public PageResponse<StarmapUexPlaceDto> waitingPlaces(
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    return PageResponse.of(
        unconfirmedUexPlaces.waiting(PaginationUtil.createUnsortedPageRequest(page, size)));
  }
}
