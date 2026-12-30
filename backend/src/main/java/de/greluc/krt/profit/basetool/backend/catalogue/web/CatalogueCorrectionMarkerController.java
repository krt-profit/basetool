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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CatalogueCorrectionMarkerService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CatalogueCorrectionMarkerService.RecordKind;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Returns the applied correction markers of one member catalogue page. */
@RestController
@RequestMapping("/api/v1/catalogue/correction-markers")
@RequiredArgsConstructor
@Tag(name = "Catalogue corrections")
@SecurityRequirement(name = "bearer-jwt")
public class CatalogueCorrectionMarkerController {

  private final CatalogueCorrectionMarkerService service;

  /**
   * Reads the markers by local catalogue id with the item detail page's role gate for items.
   *
   * @param kind the record kind
   * @param ids local catalogue ids
   * @return the markers of corrected, listed records
   */
  @GetMapping("/{kind}")
  @PreAuthorize(
      "isAuthenticated() and (#kind.name() != 'ITEM' or "
          + ItemCatalogueDetailsController.ITEM_ACCESS
          + ")")
  @Operation(summary = "Read the corrections of one page of catalogue records.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The markers by local id."),
    @ApiResponse(responseCode = "400", description = "Invalid kind, ids or batch size."),
    @ApiResponse(responseCode = "403", description = "No item detail access.")
  })
  public CatalogueCorrectionMarkersDto catalogueCorrectionMarkers(
      @PathVariable RecordKind kind,
      @RequestParam @Size(min = 1, max = CatalogueCorrectionMarkersDto.MAX_RECORDS)
          List<@NotNull UUID> ids) {
    return service.markers(kind, ids);
  }
}
