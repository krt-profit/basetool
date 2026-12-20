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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionLinkAdminDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionLinkAdminService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapLinkAction;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexFactionOptionDto;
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
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalogue-curator endpoints of the faction reputations' UEX faction links (REQ-P4K-110,
 * REQ-SEC-095).
 *
 * <ul>
 *   <li>{@code GET /} — the faction reputations with their UEX faction links, filtered and paged.
 *   <li>{@code GET /uex-factions} — the UEX factions whose name contains a fragment.
 *   <li>{@code PUT /{id}/uex-link} — set, clear or release a faction reputation's link by hand.
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/factions")
@RequiredArgsConstructor
@PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
@Tag(
    name = "Admin – Factions",
    description =
        "Administrator endpoints for the P4K faction reputations and their links to the UEX"
            + " factions.")
@SecurityRequirement(name = "bearer-jwt")
public class AdminFactionLinkController {

  private final FactionLinkAdminService service;

  /**
   * An admin's change of a faction reputation's UEX faction link, compare-and-set on the link the
   * admin saw.
   *
   * @param action set, clear or release
   * @param uexFactionId the UEX faction to link for {@code SET}, else ignored
   * @param expectedUexFactionId the link the admin saw, or {@code null}
   * @param expectedManual the manual flag the admin saw
   */
  public record FactionUexLinkRequest(
      @NotNull StarmapLinkAction action,
      @Nullable UUID uexFactionId,
      @Nullable UUID expectedUexFactionId,
      @NotNull Boolean expectedManual) {}

  /**
   * Pages the faction reputations.
   *
   * @param query a fragment of the English name or the class name, or none
   * @param unlinkedOnly whether only faction reputations without a UEX faction are listed
   * @param page zero-based page index
   * @param size page size
   * @param sort sort terms over {@code name} and {@code className}
   * @return the page of faction reputations
   */
  @GetMapping
  @Operation(summary = "List the P4K faction reputations with their UEX faction links.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The faction reputations."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public PageResponse<FactionLinkAdminDto> factions(
      @RequestParam(required = false) @Nullable String query,
      @RequestParam(required = false, defaultValue = "false") boolean unlinkedOnly,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size,
      @RequestParam(required = false) @Nullable String sort) {
    return PageResponse.of(
        service.factions(
            StringNormalization.trimToNull(query),
            unlinkedOnly,
            PaginationUtil.createPageRequest(
                page, size, sort, Set.of("name", "className"), "className")));
  }

  /**
   * Finds UEX factions to link a faction reputation to.
   *
   * @param query a fragment of the UEX faction's name
   * @return the matching UEX factions in name order
   */
  @GetMapping("/uex-factions")
  @Operation(summary = "Find the UEX factions whose name contains a fragment.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The UEX factions."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  public List<UexFactionOptionDto> uexFactions(@RequestParam String query) {
    return service.uexFactions(query);
  }

  /**
   * Sets, clears or releases a faction reputation's UEX faction link by hand.
   *
   * @param id the faction reputation
   * @param request the change and the link the admin saw
   * @return the faction reputation after the change
   */
  @PutMapping("/{id}/uex-link")
  @Operation(summary = "Set, clear or release a P4K faction reputation's UEX faction link by hand.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The faction reputation."),
    @ApiResponse(responseCode = "400", description = "A link names no UEX faction."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(
        responseCode = "404",
        description = "No faction reputation or UEX faction with the given id."),
    @ApiResponse(
        responseCode = "409",
        description = "The faction reputation's link changed since it was read.")
  })
  public FactionLinkAdminDto changeLink(
      @PathVariable("id") UUID id, @RequestBody @Valid FactionUexLinkRequest request) {
    return service.changeLink(
        id,
        request.action(),
        request.uexFactionId(),
        request.expectedUexFactionId(),
        request.expectedManual());
  }
}
