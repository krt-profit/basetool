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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeConceptOverrideService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeListing;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairsService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.ShipTypeLoanerPairDto;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-mostly REST surface over the ship-type catalog owned by {@code UexVehicleService}, plus the
 * admin-only visibility toggle and concept-ship override.
 *
 * <p>The class-level {@code isAuthenticated()} gate is the floor for every endpoint; a method-level
 * gate still wins (REQ-SEC-052).
 */
@RestController
@RequestMapping("/api/v1/ship-types")
@RequiredArgsConstructor
@Transactional
@PreAuthorize("isAuthenticated()")
public class ShipTypeController {

  private final ShipTypeService shipTypeService;
  private final ShipTypeMapper shipTypeMapper;
  private final ShipTypeConceptOverrideService conceptOverrideService;
  private final LoanerPairsService loanerPairs;
  private final AuthHelperService authHelperService;

  /**
   * Paged list with whitelist-enforced sort. Uses the slim {@link ShipTypeMapper#toDto} projection
   * to avoid exposing the heavy fields needed elsewhere. A non-blank {@code query} narrows it to
   * the ship types whose name contains it case-insensitively.
   *
   * @param page zero-based page index
   * @param size page size, clamped to the default ceiling
   * @param sort sort terms over {@code name} and {@code id}
   * @param includeHidden true for every ship type, hidden and retired ones included
   * @param holdable true for the ship types a member may hold, concept ships included; {@code
   *     includeHidden} wins
   * @param query optional name fragment
   * @return paged ship-type DTOs
   */
  @GetMapping
  public PageResponse<ShipTypeDto> getAllShipTypes(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort,
      @RequestParam(required = false, defaultValue = "false") boolean includeHidden,
      @RequestParam(required = false, defaultValue = "false") boolean holdable,
      @RequestParam(required = false) String query) {
    Pageable pageable =
        PaginationUtil.createPageRequest(page, size, sort, Set.of("name", "id"), "name");
    String search = StringNormalization.trimToNull(query);
    ShipTypeListing listing = ShipTypeListing.of(includeHidden, holdable);
    return PageResponse.of(
        search == null
            ? shipTypeService.getAllShipTypes(pageable, listing)
            : shipTypeService.searchShipTypes(search, listing, pageable));
  }

  /**
   * Lists the loaner pairs of the column „Loaner" on {@code /ship-data} (REQ-ADMIN-001), hidden
   * types included: a member reads the pairs that grant now, an administrator every pair of the tab
   * „Paare" with its mark.
   *
   * @return the pairs by granting type, then by loaner
   */
  @GetMapping("/loaner-pairs")
  @Operation(
      summary = "Read the loaner pairs of the ship catalogue.",
      description =
          "Every pair names its granting ship type and its loaner type. A member reads the pairs"
              + " that grant now and no mark; an administrator reads every pair the loaner matrix"
              + " tab lists, with its mark ARTICLE, OWN_ENTRY, SWITCHED_OFF or RESTING. No article"
              + " text is returned.")
  @ApiResponses({@ApiResponse(responseCode = "200", description = "The pairs.")})
  public List<ShipTypeLoanerPairDto> getLoanerPairs() {
    return loanerPairs.shipDataPairs(authHelperService.isAdmin());
  }

  /**
   * Returns the ship type DTO.
   *
   * @param id ship type id
   * @return the ship type DTO
   */
  @GetMapping("/{id}")
  public ShipTypeDto getShipType(@PathVariable @NotNull UUID id) {
    return shipTypeService.getShipType(id);
  }

  /**
   * Toggles the hidden flag. ADMIN-only.
   *
   * @param id ship type id
   * @param hidden new flag value
   * @return the persisted DTO
   */
  @PutMapping("/{id}/visibility")
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ShipTypeDto updateShipTypeVisibility(
      @PathVariable @NotNull UUID id, @RequestParam boolean hidden) {
    return shipTypeMapper.toDto(shipTypeService.updateShipTypeVisibility(id, hidden));
  }

  /**
   * Sets a ship type's concept-ship override (REQ-P4K-081). ADMIN-only, as the visibility toggle.
   *
   * @param id ship type id
   * @param request the override wanted and the counter the admin last saw
   * @return the ship type after the change
   */
  @PutMapping("/{id}/concept-override")
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  @Operation(
      summary = "Set a ship type's concept-ship override.",
      description =
          "AUTOMATIC lets the sources decide, CONCEPT_SHIP and FLIGHT_READY force the mark. A"
              + " concept ship stays holdable unless hidden: the hangar pickers offer it and a"
              + " hangar write may set it, while no mission, template or profit calculation takes"
              + " it. The request names the wanted override, so repeating it changes nothing.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The ship type."),
    @ApiResponse(responseCode = "400", description = "The request names no override or counter."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No ship type with the given id."),
    @ApiResponse(
        responseCode = "409",
        description = "The override changed since the caller read it; reload and retry.")
  })
  public ShipTypeDto updateConceptOverride(
      @PathVariable @NotNull UUID id, @RequestBody @Valid @NotNull ConceptOverrideRequest request) {
    return conceptOverrideService.change(
        id, request.state(), Objects.requireNonNull(request.version()));
  }
}
