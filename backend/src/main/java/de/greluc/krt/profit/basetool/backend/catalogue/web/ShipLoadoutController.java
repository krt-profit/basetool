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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipLoadoutService;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member reads of a ship type's default loadout from the game files and of the items its ports take
 * by the fit rule (REQ-P4K-103).
 */
@RestController
@RequestMapping("/api/v1/ship-types/{id}/loadout")
@RequiredArgsConstructor
@PreAuthorize(
    "hasAnyRole('" + Roles.ADMIN + "','" + Roles.LOGISTICIAN + "','" + Roles.KRT_MEMBER + "')")
public class ShipLoadoutController {

  private final ShipLoadoutService service;

  /**
   * Returns the ports of a ship type's default loadout with their constraints.
   *
   * @param id the ship type
   * @return the shown ports with their paths, sizes, types, tags and factory occupants
   */
  @GetMapping
  @Operation(
      summary = "Read the default loadout of a ship type.",
      description =
          "The ports of the ship type's default loadout from the game files, in game order, with"
              + " the path that names each port, its sizes, item types, fixed flag, offered and"
              + " required tags, factory occupant and nested ports. Ports the game hides or that"
              + " take no item type are left out.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout; no ports without a tree."),
    @ApiResponse(responseCode = "404", description = "No ship type with this id.")
  })
  public ShipLoadoutDto getLoadout(@PathVariable @NotNull UUID id) {
    return service.loadout(id);
  }

  /**
   * Returns the catalogue items one port takes by the fit rule.
   *
   * @param id the ship type
   * @param path the port names from the ship down, joined with {@code /}, compared ignoring case
   * @param mountedItemId the item mounted at the port above, whose own ports count; without it the
   *     factory one
   * @param page zero-based page index
   * @param size page size, clamped to the default ceiling
   * @return the items that fit and those the rule cannot verify, the factory occupant first
   */
  @GetMapping("/fitting-items")
  @Operation(
      summary = "Read the items a loadout port of a ship type takes.",
      description =
          "Judges every item of a type the port names, and the port's factory occupant, by the"
              + " fit rule: type and subtype, size range, the tags the port requires and the tags"
              + " the item requires. Lists the items that fit and those whose fit the catalogue"
              + " cannot verify, each with its verdict and reasons; items that do not fit are"
              + " left out. With mountedItemId, the item mounted at the port above, a port below a"
              + " swapped part is judged by that part's own ports.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The judged items."),
    @ApiResponse(responseCode = "404", description = "No ship type with this id or no such port.")
  })
  public PageResponse<LoadoutFitDto> getFittingItems(
      @PathVariable @NotNull UUID id,
      @RequestParam @NotNull String path,
      @RequestParam(required = false) @Nullable UUID mountedItemId,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    return PageResponse.of(
        service.fittingItems(
            id, path, mountedItemId, PaginationUtil.createUnsortedPageRequest(page, size)));
  }
}
