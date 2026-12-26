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

package de.greluc.krt.profit.basetool.backend.hangar.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoanerLinksDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipMapper;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipReadinessDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetviewImportResponseDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarAccessPolicy;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarFittedResetService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportChoicesDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarImportService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerLinks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOrgUnitService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOriginService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarUnitOverviewService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.OwnShipFilter;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SetHomeLocationRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SetHomeLocationResponseDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOrgUnitResultDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SquadronConceptShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST surface for the personal hangar, the squadron-wide overview, the admin per-user hangar and
 * the third-party ship-export JSON import.
 *
 * <p>{@code /my-ships} derives the owner from the JWT; {@code /admin/users/{userId}/ships} is
 * ADMIN-only. The class-level {@code isAuthenticated()} gate is only the floor (REQ-SEC-052); the
 * squadron overview, its box of concept ships and the home-location bulk edit carry {@link
 * #HANGAR_ACCESS} on the method, which the URL rule repeats.
 */
@RestController
@RequestMapping("/api/v1/hangar")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class HangarController {

  /**
   * Authority gate of the squadron overview, its box of concept ships and the home-location bulk
   * edit: {@code HANGAR_READ}, {@code HANGAR_WRITE} or {@code ROLE_ADMIN}, the same set as the
   * {@code /api/v1/hangar/**} URL rule.
   */
  public static final String HANGAR_ACCESS =
      "hasAnyAuthority('"
          + Permissions.HANGAR_READ
          + "','"
          + Permissions.HANGAR_WRITE
          + "','"
          + Roles.ROLE_PREFIX
          + Roles.ADMIN
          + "')";

  private final HangarService hangarService;
  private final HangarShipOrgUnitService shipOrgUnitService;
  private final HangarFittedResetService fittedResetService;
  private final HangarUnitOverviewService overviewService;
  private final HangarShipOriginService shipOriginService;
  private final HangarImportService hangarImportService;
  private final UserService userService;
  private final ShipMapper shipMapper;
  private final HangarAccessPolicy hangarAccessPolicy;
  private final HangarLoanerLinks loanerLinks;
  private final HangarLoanerVisibility loanerVisibility;

  /**
   * Returns one page of the calling user's own ships and loaners in the fixed personal-hangar
   * order, with the order and the optional search spanning the whole fleet (REQ-HANGAR-002); each
   * loaner and granting ship carries its relation to the other (REQ-HANGAR-042).
   *
   * @param jwt caller's JWT — its {@code sub} claim derives the owner; never read from the URL
   * @param page zero-based page index
   * @param size page size
   * @param search optional case-insensitive ship-type/manufacturer name filter; blank means none
   * @param fitted optional fitted filter; absent means fitted and unfitted ships
   * @param origin optional filter on the effective origin (REQ-HANGAR-017); absent means every
   *     origin
   * @param kind optional filter on the kind of entry (REQ-HANGAR-042); absent means the own ships
   *     and the loaners
   * @param visibility which entries the hide marks let through (REQ-HANGAR-044); absent means the
   *     own ships and the shown loaners
   * @param locationId optional filter on the storage place an entry lies at (REQ-HANGAR-045); an
   *     unknown id lists nothing
   * @return one ordered, optionally filtered page of the caller's ships
   */
  @GetMapping("/my-ships")
  @Transactional(readOnly = true)
  public PageResponse<ShipDto> getMyShips(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) Boolean fitted,
      @RequestParam(required = false) ShipOrigin origin,
      @RequestParam(required = false) ShipKind kind,
      @RequestParam(required = false) LoanerVisibility visibility,
      @RequestParam(required = false) UUID locationId) {
    Pageable pageable = PaginationUtil.createUnsortedPageRequest(page, size);
    UUID owner = userService.getUserIdFromJwt(jwt);
    OwnShipFilter filter = new OwnShipFilter(search, fitted, origin, kind, visibility, locationId);
    return hangarPage(owner, hangarService.getMyShipsFiltered(owner, filter, pageable), Set.of());
  }

  /**
   * Returns the storage places the calling user's ships and loaners lie at, the choice of the
   * page's location filter (REQ-HANGAR-045).
   *
   * @param jwt caller's JWT — its {@code sub} claim derives the owner; never read from the URL
   * @param visibility which entries the hide marks let through (REQ-HANGAR-044); absent means the
   *     own ships and the shown loaners
   * @return each place once, by name
   */
  @GetMapping("/my-ships/locations")
  @Transactional(readOnly = true)
  public List<LocationReferenceDto> getMyShipLocations(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) LoanerVisibility visibility) {
    return hangarService.getMyShipLocations(userService.getUserIdFromJwt(jwt), visibility);
  }

  /**
   * Projects one page of a member's hangar list: each loaner and granting ship carries its relation
   * to the other (REQ-HANGAR-042), each loaner its hide mark (REQ-HANGAR-044), and each ship a
   * pending relocation locks its marker (REQ-PATCH-023).
   *
   * @param owner the hangar's owner
   * @param page the listed entries
   * @param pending the ids of the listed ships a pending relocation locks
   * @return the page of DTOs
   */
  private @NotNull PageResponse<ShipDto> hangarPage(
      @NotNull UUID owner, @NotNull Page<Ship> page, @NotNull Set<UUID> pending) {
    Map<UUID, ShipLoanerLinksDto> links = loanerLinks.of(owner, page.getContent());
    Set<UUID> hidden = loanerVisibility.hiddenAmong(page.getContent());
    return PageResponse.of(
        page.map(ship ->
            shipMapper
                .toOwnerDto(ship)
                .withRelocationPending(pending.contains(ship.getId()))
                .withLoanerLinks(links.get(ship.getId()))
                .withLoanerHidden(hidden.contains(ship.getId()))));
  }

  /**
   * Returns how many ships the calling user owns and how many are fitted, the summary the home
   * dashboard's hangar-readiness widget shows (REQ-HANGAR-016).
   *
   * @param jwt caller's JWT — its {@code sub} claim derives the owner; never read from the URL
   * @param locationId optional storage place the counted ships lie at (REQ-HANGAR-045)
   * @return the caller's ship and fitted-ship counts
   */
  @GetMapping("/my-ships/readiness")
  @Transactional(readOnly = true)
  public ShipReadinessDto getMyReadiness(
      @AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID locationId) {
    return hangarService.getMyReadiness(userService.getUserIdFromJwt(jwt), locationId);
  }

  /**
   * Returns per-ship-type counts across the squadron; admins and callers with officer reach
   * additionally see the per-ship owner, location and fitted breakdown of the ships of units they
   * reach (REQ-HANGAR-001).
   *
   * @param page zero-based page index
   * @param size page size
   * @param sort sort parameter ({@code shipType.name} only)
   * @param search optional ship-type/manufacturer name filter; blank means no filter
   * @return paged overview DTOs
   */
  @GetMapping("/squadron-overview")
  @PreAuthorize(HANGAR_ACCESS)
  @Transactional(readOnly = true)
  public PageResponse<SquadronShipOverviewDto> getSquadronOverview(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort,
      @RequestParam(required = false) String search) {
    boolean includeOwnerDetails = hangarAccessPolicy.canSeeOwnerDetails();
    Pageable pageable =
        PaginationUtil.createPageRequest(
            page, size, sort, Set.of("shipType.name"), "shipType.name");
    Page<SquadronShipOverviewDto> p =
        overviewService.getSquadronOverview(pageable, includeOwnerDetails, search);
    return PageResponse.of(p);
  }

  /**
   * Returns the unit overview's box „Nicht flugbereit": per concept ship type, how many held ships
   * the caller's scope counts, under the scope and the search of the type rows and with the owner
   * rows for officer reach (REQ-HANGAR-001, -003). Concept ships count in none of the type rows.
   *
   * @param search optional ship-type/manufacturer name filter; blank means no filter
   * @return one row per concept ship type with ships in scope, in name order
   */
  @Operation(summary = "List the held concept ships of the unit overview per type")
  @GetMapping("/squadron-concept-ships")
  @PreAuthorize(HANGAR_ACCESS)
  @Transactional(readOnly = true)
  public List<SquadronConceptShipDto> getSquadronConceptShips(
      @RequestParam(required = false) String search) {
    return overviewService.getConceptShips(hangarAccessPolicy.canSeeOwnerDetails(), search);
  }

  /**
   * Answers whether the caller's unit overview shows the ships of one org unit, the check behind a
   * subscribe to that unit's live-sync room (REQ-HANGAR-003, ADR-0260).
   *
   * @param orgUnitId the org unit
   * @return 204 when the unit overview admits the unit; 403 otherwise
   */
  @Operation(summary = "Check access to an org unit's hangar overview")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The unit overview shows this unit"),
    @ApiResponse(responseCode = "403", description = "It does not")
  })
  @GetMapping("/units/{orgUnitId}/overview-access")
  @PreAuthorize(HANGAR_ACCESS)
  public ResponseEntity<Void> unitOverviewAccess(@PathVariable @NotNull UUID orgUnitId) {
    if (!hangarAccessPolicy.canSeeUnitHangar(orgUnitId)) {
      throw new AccessDeniedException("The unit overview does not show this org unit");
    }
    return ResponseEntity.noContent().build();
  }

  /**
   * Adds a ship to the calling user's hangar.
   *
   * @return the persisted ship DTO
   */
  @PostMapping("/ships")
  @PreAuthorize("isAuthenticated()")
  @Transactional
  public ShipDto addShip(
      @AuthenticationPrincipal Jwt jwt, @RequestBody @Valid ShipRequestDto shipRequest) {
    return shipMapper.toOwnerDto(
        hangarService.addShip(userService.getUserIdFromJwt(jwt), shipRequest));
  }

  /**
   * Updates one of the calling user's ships. Service-layer ownership check ensures cross-user
   * access is rejected.
   *
   * @return the persisted ship DTO
   */
  @PutMapping("/ships/{id}")
  @PreAuthorize("isAuthenticated() and @hangarAccessPolicy.canEditShip(#id)")
  @Transactional
  public ShipDto updateMyShip(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull ShipRequestDto shipRequest) {
    return shipMapper.toOwnerDto(
        hangarService.updateShip(userService.getUserIdFromJwt(jwt), id, shipRequest).ship());
  }

  /**
   * Changes the owning org unit of one of the calling user's ships to one of their direct
   * memberships or none (REQ-HANGAR-009).
   *
   * @param jwt caller's JWT; its {@code sub} claim must own the ship
   * @param id ship id
   * @param request the new org unit and the unit counter the caller last saw
   * @return the ship as it is after the change
   */
  @Operation(
      summary = "Change a ship's org unit",
      description =
          "Moves one of the caller's ships into one of the caller's direct org units, or out of"
              + " every unit. Guarded by the ship's owningOrgUnitVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Ship as it is after the change"),
    @ApiResponse(responseCode = "400", description = "Target is not a direct membership"),
    @ApiResponse(responseCode = "403", description = "Ship belongs to someone else"),
    @ApiResponse(responseCode = "409", description = "Stale owningOrgUnitVersion")
  })
  @PutMapping("/ships/{id}/org-unit")
  @PreAuthorize("isAuthenticated() and @hangarAccessPolicy.canEditShip(#id)")
  @Transactional
  public ShipDto changeMyShipOrgUnit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull ShipOrgUnitRequestDto request) {
    return shipMapper.toOwnerDto(
        shipOrgUnitService.changeShipOrgUnit(
            userService.getUserIdFromJwt(jwt),
            id,
            request.orgUnitId(),
            request.owningOrgUnitVersion()));
  }

  /**
   * Changes the owning org unit of a selection of the calling user's ships to one of their direct
   * memberships or none, in one transaction (REQ-HANGAR-010).
   *
   * @param jwt caller's JWT; its {@code sub} claim must own every selected ship
   * @param request the selected ships and the new org unit
   * @return how many ships moved and how many already were in the target
   */
  @Operation(
      summary = "Change the org unit of several ships",
      description =
          "Moves a selection of the caller's ships into one of the caller's direct org units, or"
              + " out of every unit. Ships already there are skipped; an unknown or a foreign ship"
              + " refuses the whole selection.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(
        responseCode = "400",
        description = "Empty or oversized selection, or a target outside the direct memberships"),
    @ApiResponse(responseCode = "403", description = "A selected ship belongs to someone else"),
    @ApiResponse(responseCode = "404", description = "A selected ship does not exist")
  })
  @PostMapping("/ships/bulk-org-unit")
  @PreAuthorize(HANGAR_ACCESS)
  public ShipBulkOrgUnitResultDto bulkChangeMyShipsOrgUnit(
      @AuthenticationPrincipal Jwt jwt,
      @RequestBody @Valid @NotNull ShipBulkOrgUnitRequestDto request) {
    return shipOrgUnitService.bulkChangeShipOrgUnit(
        userService.getUserIdFromJwt(jwt), request.shipIds(), request.orgUnitId());
  }

  /**
   * Marks a selection of the calling user's ships as pledged or bought in-game, in one transaction
   * (REQ-HANGAR-018).
   *
   * @param jwt caller's JWT; its {@code sub} claim must own every selected ship
   * @param request the selected ships and the origin
   * @return how many ships changed and how many were skipped
   */
  @Operation(
      summary = "Change the origin of several ships",
      description =
          "Marks a selection of the caller's ships as PLEDGE or IN_GAME. Ships that already have"
              + " the origin, and ships an import locked to PLEDGE, are skipped; an unknown or a"
              + " foreign ship refuses the whole selection.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(
        responseCode = "400",
        description = "Empty or oversized selection, or an origin other than PLEDGE or IN_GAME"),
    @ApiResponse(responseCode = "403", description = "A selected ship belongs to someone else"),
    @ApiResponse(responseCode = "404", description = "A selected ship does not exist")
  })
  @PostMapping("/ships/bulk-origin")
  @PreAuthorize(HANGAR_ACCESS)
  public ShipBulkOriginResultDto bulkChangeMyShipsOrigin(
      @AuthenticationPrincipal Jwt jwt,
      @RequestBody @Valid @NotNull ShipBulkOriginRequestDto request) {
    return shipOriginService.bulkChangeOrigin(
        userService.getUserIdFromJwt(jwt), request.shipIds(), request.origin());
  }

  /**
   * Deletes one of the calling user's ships. Mission-unit references are detached before delete.
   */
  @DeleteMapping("/ships/{id}")
  @PreAuthorize("isAuthenticated() and @hangarAccessPolicy.canEditShip(#id)")
  public void deleteMyShip(@AuthenticationPrincipal Jwt jwt, @PathVariable @NotNull UUID id) {
    hangarService.deleteShip(userService.getUserIdFromJwt(jwt), id);
  }

  /**
   * Removes every ship the calling user owns. Mission-unit references to those ships are detached
   * before delete so no FK constraint fires.
   *
   * @return 204 No Content
   */
  @Operation(
      summary = "Delete all own ships",
      description =
          "Deletes all ships of the authenticated user. Links to mission units are safely"
              + " dissolved.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "All ships deleted successfully"),
    @ApiResponse(responseCode = "401", description = "Not authenticated"),
    @ApiResponse(responseCode = "403", description = "Not authorized")
  })
  @DeleteMapping("/ships")
  @PreAuthorize("hasAuthority('" + Permissions.HANGAR_WRITE + "')")
  public ResponseEntity<Void> deleteAllMyShips(@AuthenticationPrincipal Jwt jwt) {
    hangarService.deleteAllShipsForUser(userService.getUserIdFromJwt(jwt));
    return ResponseEntity.noContent().build();
  }

  /**
   * Admin-only: lists a target user's ships and loaners in the order of „Meine Schiffe"
   * (REQ-HANGAR-002, REQ-HANGAR-011). User id comes from the path (not the JWT) so admins can
   * inspect any user's fleet; a ship a pending relocation locks carries {@code relocationPending}
   * (REQ-PATCH-023), each loaner and granting ship its relation to the other (REQ-HANGAR-042), and
   * each loaner its hide mark (REQ-HANGAR-044). The search and the kind filter „Alle · Schiffe ·
   * Loaner" narrow the list as on „Meine Schiffe", whose counts are the totals of the narrowed
   * lists.
   *
   * @param userId the hangar's owner
   * @param page zero-based page index
   * @param size page size
   * @param search optional case-insensitive ship-type/manufacturer name filter; blank means none
   * @param kind optional filter on the kind of entry (REQ-HANGAR-042); absent means the own ships
   *     and the loaners
   * @param visibility which entries the hide marks let through (REQ-HANGAR-044); absent means the
   *     own ships and the shown loaners
   * @return paged ship DTOs
   */
  @GetMapping("/admin/users/{userId}/ships")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional(readOnly = true)
  public PageResponse<ShipDto> getUserShips(
      @PathVariable @NotNull UUID userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) ShipKind kind,
      @RequestParam(required = false) LoanerVisibility visibility) {
    Pageable pageable = PaginationUtil.createUnsortedPageRequest(page, size);
    Page<Ship> p =
        hangarService.getMyShipsFiltered(
            userId, new OwnShipFilter(search, null, null, kind, visibility, null), pageable);
    return hangarPage(userId, p, hangarService.relocationPendingShips(p.getContent()));
  }

  /** Admin-only: adds a ship to a target user's hangar. */
  @PostMapping("/admin/users/{userId}/ships")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional
  public ShipDto addUserShip(
      @PathVariable @NotNull UUID userId, @RequestBody @Valid ShipRequestDto shipRequest) {
    return shipMapper.toOwnerDto(hangarService.addShipByAdmin(userId, shipRequest));
  }

  /** Admin-only: updates a target user's ship. */
  @PutMapping("/admin/users/{userId}/ships/{shipId}")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional
  public ShipDto updateUserShip(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID shipId,
      @RequestBody @Valid @NotNull ShipRequestDto shipRequest) {
    return shipMapper.toOwnerDto(hangarService.updateShipByAdmin(userId, shipId, shipRequest));
  }

  /**
   * Admin-only: changes the owning org unit of a target user's ship to one of that user's direct
   * memberships or none, and tells the user (REQ-HANGAR-012).
   *
   * @param userId the ship's owner
   * @param shipId ship id
   * @param request the new org unit and the unit counter the admin last saw
   * @return the ship as it is after the change
   */
  @Operation(
      summary = "Change the org unit of a member's ship",
      description =
          "Moves a member's ship into one of the member's direct org units, or out of every unit."
              + " Guarded by the ship's owningOrgUnitVersion only; the member is notified.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Ship as it is after the change"),
    @ApiResponse(
        responseCode = "400",
        description = "Target is not a direct membership of the member"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or ship of another member"),
    @ApiResponse(responseCode = "409", description = "Stale owningOrgUnitVersion")
  })
  @PutMapping("/admin/users/{userId}/ships/{shipId}/org-unit")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional
  public ShipDto changeUserShipOrgUnit(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID shipId,
      @RequestBody @Valid @NotNull ShipOrgUnitRequestDto request) {
    return shipMapper.toOwnerDto(
        shipOrgUnitService.changeShipOrgUnitByAdmin(
            userId, shipId, request.orgUnitId(), request.owningOrgUnitVersion()));
  }

  /**
   * Admin-only: changes the owning org unit of a selection of a target user's ships in one
   * transaction, and tells the user once (REQ-HANGAR-012).
   *
   * @param userId the ships' owner
   * @param request the selected ships and the new org unit
   * @return how many ships moved and how many already were in the target
   */
  @Operation(
      summary = "Change the org unit of several ships of a member",
      description =
          "Moves a selection of a member's ships into one of the member's direct org units, or"
              + " out of every unit. Ships already there are skipped; an unknown ship or one of"
              + " another member refuses the whole selection. The member is notified once.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(
        responseCode = "400",
        description = "Empty or oversized selection, or a target outside the direct memberships"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or ship of another member"),
    @ApiResponse(responseCode = "404", description = "A selected ship does not exist")
  })
  @PostMapping("/admin/users/{userId}/ships/bulk-org-unit")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  public ShipBulkOrgUnitResultDto bulkChangeUserShipsOrgUnit(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Valid @NotNull ShipBulkOrgUnitRequestDto request) {
    return shipOrgUnitService.bulkChangeShipOrgUnitByAdmin(
        userId, request.shipIds(), request.orgUnitId());
  }

  /**
   * Admin-only: marks a selection of a target user's ships as pledged or bought in-game in one
   * transaction, and tells the user once (REQ-HANGAR-018).
   *
   * @param userId the ships' owner
   * @param request the selected ships and the origin
   * @return how many ships changed and how many were skipped
   */
  @Operation(
      summary = "Change the origin of several ships of a member",
      description =
          "Marks a selection of a member's ships as PLEDGE or IN_GAME. Ships that already have the"
              + " origin, and ships an import locked to PLEDGE, are skipped; an unknown ship or one"
              + " of another member refuses the whole selection. The member is notified once.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(
        responseCode = "400",
        description = "Empty or oversized selection, or an origin other than PLEDGE or IN_GAME"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or ship of another member"),
    @ApiResponse(responseCode = "404", description = "A selected ship does not exist")
  })
  @PostMapping("/admin/users/{userId}/ships/bulk-origin")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  public ShipBulkOriginResultDto bulkChangeUserShipsOrigin(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Valid @NotNull ShipBulkOriginRequestDto request) {
    return shipOriginService.bulkChangeOriginByAdmin(userId, request.shipIds(), request.origin());
  }

  /** Admin-only: deletes a target user's ship. */
  @DeleteMapping("/admin/users/{userId}/ships/{shipId}")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  public void deleteUserShip(
      @PathVariable @NotNull UUID userId, @PathVariable @NotNull UUID shipId) {
    hangarService.deleteShipByAdmin(userId, shipId);
  }

  /**
   * Imports a ship export (CCU Game Fleetview, HangarXPLOR, Fleetyards, StarJump FleetViewer or
   * Hangar Extension JSON or CSV; format auto-detected), creating only missing rows owned by the
   * caller.
   *
   * @param jwt caller's JWT — its {@code sub} claim becomes the new rows' owner id
   * @param file uploaded export file
   * @param choices the member's choices for ambiguous names and possible loaners, sent with a
   *     repeated import of the same file, or {@code null} on a first import (REQ-HANGAR-015,
   *     REQ-HANGAR-019)
   * @return import summary: the counts, the unmatched names, the ambiguous names with options and
   *     the possible loaners, possible former loaners and added loaners
   */
  @PostMapping("/import/ships")
  @PreAuthorize("isAuthenticated()")
  @Transactional
  public FleetviewImportResponseDto importShips(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam("file") @NotNull MultipartFile file,
      @RequestPart(value = "choices", required = false) @Valid @Nullable
          HangarImportChoicesDto choices) {
    return hangarImportService.importShips(
        userService.getUserIdFromJwt(jwt),
        file,
        choices == null ? HangarImportChoicesDto.NONE : choices);
  }

  /**
   * Bulk reset of the {@code fitted} flag on the ships of the units the caller reaches as officer;
   * an admin resets every ship in scope.
   */
  @PostMapping("/ships/reset-fitted")
  @PreAuthorize("@hangarAccessPolicy.canResetFitted()")
  public void resetAllFittedStatus() {
    fittedResetService.resetAllFittedStatus();
  }

  /**
   * Bulk-sets the chosen curated home location on every ship the calling user owns. The location id
   * comes from the request body; the owner is derived from the JWT, so the action can never touch
   * another user's ships.
   *
   * @param jwt caller's JWT — its {@code sub} claim is the owner whose ships are updated
   * @param request the curated home location id
   * @return the number of ships updated
   */
  @NotNull
  @Operation(
      summary = "Set home location for all own ships",
      description =
          "Sets the location of all ships of the authenticated user to the chosen, curated"
              + " home location.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Number of ships updated"),
    @ApiResponse(responseCode = "400", description = "Invalid or missing home location"),
    @ApiResponse(responseCode = "401", description = "Not authenticated")
  })
  @PostMapping("/ships/home-location")
  @PreAuthorize(HANGAR_ACCESS)
  @Transactional
  public SetHomeLocationResponseDto setHomeLocationForMyShips(
      @AuthenticationPrincipal Jwt jwt,
      @RequestBody @Valid @NotNull SetHomeLocationRequestDto request) {
    int updated =
        hangarService.setHomeLocationForMyShips(
            userService.getUserIdFromJwt(jwt), request.locationId());
    return new SetHomeLocationResponseDto(updated);
  }
}
