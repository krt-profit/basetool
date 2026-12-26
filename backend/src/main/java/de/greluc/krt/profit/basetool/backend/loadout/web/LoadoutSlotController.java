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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutSwapService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Carries parts from slot to slot of the caller's own loadouts: the plan of a swap
 * (REQ-LOADOUT-006) and the move of an entry (REQ-LOADOUT-018).
 */
@RestController
@RequestMapping("/api/v1/loadouts/{loadoutId}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutSlotController {

  private final LoadoutSwapService swaps;
  private final LoadoutCommands commands;

  /**
   * Works out what a new part takes over from the one it replaces. It writes nothing.
   *
   * @param loadoutId the loadout
   * @param request the slots at present and the slot with its new part
   * @param userId the caller, from the token
   * @return the slots after the swap and the parts that are not taken over
   */
  @PostMapping("/swap-plan")
  @Operation(
      summary = "Work out which parts a new part takes over from the one it replaces.",
      description = "Writes nothing; the answered slots are saved with the equipment.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The slots and the parts left out."),
    @ApiResponse(
        responseCode = "400",
        description =
            "LOADOUT_SLOT_NAMED_TWICE, LOADOUT_SLOT_NOT_SETTABLE, LOADOUT_PART_DOES_NOT_FIT,"
                + " LOADOUT_ITEM_RETIRED, LOADOUT_ITEM_UNKNOWN or LOADOUT_QUALITY_NOT_ALLOWED,"
                + " each with the slots."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(responseCode = "409", description = "LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutSwapDto planLoadoutSwap(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutSwapRequest request,
      @CurrentUserId UUID userId) {
    return swaps.plan(userId, loadoutId, request);
  }

  /**
   * Moves an entry with everything below it to another slot.
   *
   * @param loadoutId the loadout
   * @param request the two slots, the confirmation and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the loadout after the move, with the entries that stayed
   */
  @PostMapping("/moves")
  @Operation(summary = "Move an entry with everything below it to another slot of the loadout.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout after the move."),
    @ApiResponse(
        responseCode = "400",
        description =
            "LOADOUT_SLOT_NOT_SETTABLE, LOADOUT_PART_DOES_NOT_FIT, LOADOUT_ITEM_RETIRED or"
                + " LOADOUT_ITEM_UNKNOWN, each with the slots."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout or entry."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The slots changed meanwhile, LOADOUT_TARGET_OCCUPIED or"
                + " LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutMoveDto moveLoadoutEntry(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutMoveRequest request,
      @CurrentUserId UUID userId) {
    return commands.moveEntry(userId, loadoutId, request, NotesAccess.GRANTED);
  }
}
