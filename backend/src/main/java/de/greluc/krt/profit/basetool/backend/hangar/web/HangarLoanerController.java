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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipMapper;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerLinks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.ShipTypeLoanersDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST surface of the loaners in „Meine Schiffe" and the admin member hangar (REQ-HANGAR-042): the
 * edit of a loaner's location and fitted mark by its holder and by an admin, and the loaners each
 * concept ship type grants. A loaner's unit changes through the ship's unit change of {@link
 * HangarController}; every other write a loaner does not take is refused there.
 */
@RestController
@RequestMapping("/api/v1/hangar")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class HangarLoanerController {

  private final HangarLoanerService loanerService;
  private final HangarLoanerLinks loanerLinks;
  private final UserService userService;
  private final ShipMapper shipMapper;

  /**
   * Changes the location and the fitted mark of one of the caller's loaners.
   *
   * @param jwt caller's JWT; its {@code sub} claim must hold the loaner
   * @param id the loaner's row id
   * @param request the new location and fitted mark and the version the caller last saw
   * @return the loaner as it is after the edit
   */
  @Operation(
      summary = "Edit one of the caller's loaners",
      description =
          "Changes the location and the fitted mark of a loaner the caller holds, under its row"
              + " version. A loaner has no name, insurance or origin; its unit changes through the"
              + " ship's org-unit change.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Loaner as it is after the edit"),
    @ApiResponse(responseCode = "400", description = "Missing version or unknown location"),
    @ApiResponse(responseCode = "403", description = "Loaner of another member"),
    @ApiResponse(responseCode = "404", description = "No loaner has the id"),
    @ApiResponse(responseCode = "409", description = "Stale version")
  })
  @PutMapping("/loaners/{id}")
  @PreAuthorize("isAuthenticated() and @hangarAccessPolicy.canEditShip(#id)")
  @Transactional
  public ShipDto updateMyLoaner(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerRequestDto request) {
    return shipMapper.toOwnerDto(
        loanerService.updateLoaner(userService.getUserIdFromJwt(jwt), id, request));
  }

  /**
   * Admin-only: changes the location and the fitted mark of a member's loaner and tells the member
   * (REQ-HANGAR-008).
   *
   * @param userId the loaner's holder
   * @param loanerId the loaner's row id
   * @param request the new location and fitted mark and the version the admin last saw
   * @return the loaner as it is after the edit
   */
  @Operation(
      summary = "Edit a member's loaner",
      description =
          "Changes the location and the fitted mark of a member's loaner under its row version;"
              + " the member is notified.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Loaner as it is after the edit"),
    @ApiResponse(responseCode = "400", description = "Missing version or unknown location"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or loaner of another member"),
    @ApiResponse(responseCode = "404", description = "No loaner has the id"),
    @ApiResponse(responseCode = "409", description = "Stale version")
  })
  @PutMapping("/admin/users/{userId}/loaners/{loanerId}")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional
  public ShipDto updateUserLoaner(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID loanerId,
      @RequestBody @Valid @NotNull LoanerRequestDto request) {
    return shipMapper.toOwnerDto(loanerService.updateLoanerByAdmin(userId, loanerId, request));
  }

  /**
   * Lists the loaners each concept ship type grants under the applied loaner matrix revision, the
   * hint „Gewährt Loaner: …" of the ship dialogs.
   *
   * @return one entry per concept ship type that grants a loaner
   */
  @Operation(summary = "List the loaners each concept ship type grants")
  @GetMapping("/loaner-grants")
  @PreAuthorize(HangarController.HANGAR_ACCESS)
  @Transactional(readOnly = true)
  public List<ShipTypeLoanersDto> getLoanerGrants() {
    return loanerLinks.conceptTypeGrants();
  }
}
