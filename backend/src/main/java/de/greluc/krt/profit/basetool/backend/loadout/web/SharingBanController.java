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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharingBanAdministration;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharingBanDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints with which administrators ban members from sharing by code (REQ-LOADOUT-042). */
@RestController
@RequestMapping("/api/v1/loadouts/sharing-bans")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Sharing bans", description = "The members who may not share by code.")
@SecurityRequirement(name = "bearer-jwt")
public class SharingBanController {

  private static final String DEFAULT_PAGE_SIZE = "50";
  private static final int MAX_PAGE_SIZE = 100;

  private final SharingBanAdministration bans;

  /**
   * Lists the banned members, the latest ban first.
   *
   * @param page the page, from 0
   * @param size how many bans a page holds
   * @return the bans of the page
   */
  @GetMapping
  @Operation(summary = "List the members who may not share by code, the latest ban first.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The bans of the page."),
    @ApiResponse(responseCode = "400", description = "The page or its size is out of range.")
  })
  public PageResponse<SharingBanDto> listSharingBans(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) @Min(1) @Max(MAX_PAGE_SIZE) int size) {
    return PageResponse.of(bans.list(PageRequest.of(page, size)));
  }

  /**
   * Bans a member from sharing and ends everything the member shares.
   *
   * @param memberId the member
   */
  @PutMapping("/{memberId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Ban a member from sharing by code.",
      description = "Ends every loadout and route the member shares and refuses new shares.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The member is banned."),
    @ApiResponse(responseCode = "404", description = "There is no such member.")
  })
  public void setSharingBan(@PathVariable UUID memberId) {
    bans.set(memberId);
  }

  /**
   * Lifts a member's ban.
   *
   * @param memberId the member
   */
  @DeleteMapping("/{memberId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Lift a member's sharing ban.",
      description = "No ended code opens again; the member may share anew.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The member may share."),
    @ApiResponse(responseCode = "404", description = "There is no such member.")
  })
  public void liftSharingBan(@PathVariable UUID memberId) {
    bans.lift(memberId);
  }
}
