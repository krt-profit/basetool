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

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.InspectedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutMarksService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.MemberLoadoutInspection;
import de.greluc.krt.profit.basetool.backend.loadout.internal.MemberLoadoutMarksDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.MemberShipLoadoutsDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints with which administrators read a member's loadouts and delete one
 * (REQ-LOADOUT-036). None creates or edits a loadout, and none tells of notes.
 */
@RestController
@RequestMapping("/api/v1/loadouts/members/{memberId}")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Member loadouts", description = "A member's loadouts as administrators read them.")
@SecurityRequirement(name = "bearer-jwt")
public class MemberLoadoutController {

  private final MemberLoadoutInspection inspection;

  /**
   * Reads the loadout marks of some of a member's ships.
   *
   * @param memberId the member
   * @param ships the ships; one the member does not hold is left out
   * @return the marks and whether the member is banned from sharing
   */
  @GetMapping
  @Operation(summary = "Read the loadout marks of some of a member's ships.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "The marks of the ships with a loadout, and the member's sharing ban."),
    @ApiResponse(responseCode = "400", description = "Too many ships are asked for.")
  })
  public MemberLoadoutMarksDto readMemberLoadoutMarks(
      @PathVariable UUID memberId,
      @RequestParam(defaultValue = "") @Size(max = LoadoutMarksService.MAX_SHIPS)
          List<UUID> ships) {
    return inspection.marks(memberId, ships);
  }

  /**
   * Lists the loadouts of one of a member's ships.
   *
   * @param memberId the member
   * @param shipId the ship
   * @return the loadouts and which of them is active
   */
  @GetMapping("/ships/{shipId}")
  @Operation(summary = "List the loadouts of one of a member's ships.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadouts, oldest first."),
    @ApiResponse(responseCode = "404", description = "The member has no such ship.")
  })
  public MemberShipLoadoutsDto listMemberShipLoadouts(
      @PathVariable UUID memberId, @PathVariable UUID shipId) {
    return inspection.list(memberId, shipId);
  }

  /**
   * Reads one of a member's loadouts.
   *
   * @param memberId the member
   * @param loadoutId the loadout
   * @return the loadout with its values, without anything about notes
   */
  @GetMapping("/loadouts/{loadoutId}")
  @Operation(summary = "Read one of a member's loadouts, without anything about notes.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout with its values."),
    @ApiResponse(responseCode = "404", description = "The member has no such loadout.")
  })
  public InspectedLoadoutDto readMemberLoadout(
      @PathVariable UUID memberId, @PathVariable UUID loadoutId) {
    return inspection.read(memberId, loadoutId);
  }

  /**
   * Deletes one of a member's loadouts and tells the member.
   *
   * @param memberId the member
   * @param loadoutId the loadout
   */
  @DeleteMapping("/loadouts/{loadoutId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Delete one of a member's loadouts.",
      description = "Notes on it go with it. The member gets a notice.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The loadout is gone."),
    @ApiResponse(responseCode = "404", description = "The member has no such loadout.")
  })
  public void deleteMemberLoadout(@PathVariable UUID memberId, @PathVariable UUID loadoutId) {
    inspection.delete(memberId, loadoutId);
  }
}
