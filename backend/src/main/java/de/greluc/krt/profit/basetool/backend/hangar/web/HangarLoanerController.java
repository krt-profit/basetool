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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipMapper;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerLinks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerBulkVisibilityRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerBulkVisibilityResultDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerVisibilityRequestDto;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST surface of the loaners in „Meine Schiffe" and the admin member hangar (REQ-HANGAR-042): the
 * edit of a loaner's location and fitted mark by its holder and by an admin, hiding and showing
 * loaners one at a time and for a selection (REQ-HANGAR-044), and the loaners each concept ship
 * type grants. A loaner's unit changes through the ship's unit change of {@link HangarController};
 * every other write a loaner does not take is refused there.
 */
@RestController
@RequestMapping("/api/v1/hangar")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class HangarLoanerController {

  private final HangarLoanerService loanerService;
  private final HangarLoanerVisibility visibility;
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
   * Hides or shows one of the caller's loaners (REQ-HANGAR-044); hiding releases its mission units
   * with the gap notice.
   *
   * @param jwt caller's JWT; its {@code sub} claim must hold the loaner
   * @param id the loaner's row id
   * @param request whether to hide or show it
   * @return the loaner as it is after the change
   */
  @Operation(
      summary = "Hide or show one of the caller's loaners",
      description =
          "Sets or clears the caller's hide mark on the loaner's type. A hidden loaner counts"
              + " nowhere and is offered nowhere; hiding releases its mission units.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Loaner as it is after the change"),
    @ApiResponse(responseCode = "400", description = "Missing hidden flag"),
    @ApiResponse(responseCode = "403", description = "Loaner of another member"),
    @ApiResponse(responseCode = "404", description = "No loaner has the id")
  })
  @PutMapping("/loaners/{id}/visibility")
  @PreAuthorize("isAuthenticated() and @hangarAccessPolicy.canEditShip(#id)")
  @Transactional
  public ShipDto changeMyLoanerVisibility(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerVisibilityRequestDto request) {
    return visible(
        visibility.setHidden(userService.getUserIdFromJwt(jwt), id, request.hidden()),
        request.hidden());
  }

  /**
   * Hides or shows the loaners of a selection of the caller's hangar entries (REQ-HANGAR-044).
   *
   * @param jwt caller's JWT; its {@code sub} claim must hold every selected entry
   * @param request the selected entries and whether to hide or show their loaners
   * @return how many loaners changed and how many entries were skipped
   */
  @Operation(
      summary = "Hide or show the loaners of a selection",
      description =
          "Sets or clears the caller's hide marks on the selected loaners' types. Ships and loaners"
              + " already in the requested state are skipped; an unknown or a foreign entry refuses"
              + " the whole selection.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(responseCode = "400", description = "Empty or oversized selection"),
    @ApiResponse(responseCode = "403", description = "A selected entry belongs to someone else"),
    @ApiResponse(responseCode = "404", description = "A selected entry does not exist")
  })
  @PostMapping("/loaners/bulk-visibility")
  @PreAuthorize(HangarController.HANGAR_ACCESS)
  public LoanerBulkVisibilityResultDto bulkChangeMyLoanersVisibility(
      @AuthenticationPrincipal Jwt jwt,
      @RequestBody @Valid @NotNull LoanerBulkVisibilityRequestDto request) {
    return visibility.bulkSetHidden(
        userService.getUserIdFromJwt(jwt), request.shipIds(), request.hidden());
  }

  /**
   * Admin-only: hides or shows a member's loaner and tells the member (REQ-HANGAR-008,
   * REQ-HANGAR-044).
   *
   * @param userId the loaner's holder
   * @param loanerId the loaner's row id
   * @param request whether to hide or show it
   * @return the loaner as it is after the change
   */
  @Operation(
      summary = "Hide or show a member's loaner",
      description =
          "Sets or clears the member's hide mark on the loaner's type; the member is notified.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Loaner as it is after the change"),
    @ApiResponse(responseCode = "400", description = "Missing hidden flag"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or loaner of another member"),
    @ApiResponse(responseCode = "404", description = "No loaner has the id")
  })
  @PutMapping("/admin/users/{userId}/loaners/{loanerId}/visibility")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Transactional
  public ShipDto changeUserLoanerVisibility(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID loanerId,
      @RequestBody @Valid @NotNull LoanerVisibilityRequestDto request) {
    return visible(
        visibility.setHiddenByAdmin(userId, loanerId, request.hidden()), request.hidden());
  }

  /**
   * Admin-only: hides or shows the loaners of a selection of a member's hangar entries and tells
   * the member once (REQ-HANGAR-008, REQ-HANGAR-044).
   *
   * @param userId the entries' holder
   * @param request the selected entries and whether to hide or show their loaners
   * @return how many loaners changed and how many entries were skipped
   */
  @Operation(
      summary = "Hide or show the loaners of a selection of a member",
      description =
          "Sets or clears the member's hide marks on the selected loaners' types. Ships and"
              + " loaners already in the requested state are skipped; an unknown entry or one of"
              + " another member refuses the whole selection. The member is notified once.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Changed and skipped counts"),
    @ApiResponse(responseCode = "400", description = "Empty or oversized selection"),
    @ApiResponse(responseCode = "403", description = "Not an admin, or entry of another member"),
    @ApiResponse(responseCode = "404", description = "A selected entry does not exist")
  })
  @PostMapping("/admin/users/{userId}/loaners/bulk-visibility")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  public LoanerBulkVisibilityResultDto bulkChangeUserLoanersVisibility(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Valid @NotNull LoanerBulkVisibilityRequestDto request) {
    return visibility.bulkSetHiddenByAdmin(userId, request.shipIds(), request.hidden());
  }

  /**
   * Projects a loaner after a hide or a show.
   *
   * @param loaner the loaner the hide or show wrote
   * @param hidden whether it is hidden now
   * @return its DTO carrying the mark
   */
  private @NotNull ShipDto visible(@NotNull Ship loaner, boolean hidden) {
    return shipMapper.toOwnerDto(loaner).withLoanerHidden(hidden);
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
