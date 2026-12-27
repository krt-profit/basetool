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

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutEquipmentService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutViewDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutViewService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ShipLoadoutsDto;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the loadouts of the caller's own hangar ships (REQ-LOADOUT-001). The member
 * always comes from the token; another member's ship or loadout answers 404.
 */
@RestController
@RequestMapping("/api/v1/loadouts")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutController {

  private final LoadoutCommands commands;
  private final LoadoutService service;
  private final LoadoutEquipmentService equipment;
  private final LoadoutViewService views;

  /**
   * Lists the loadouts of one of the caller's ships.
   *
   * @param shipId the ship
   * @param userId the caller, from the token
   * @return the ship's loadouts, which of them is active and whether its type carries any
   */
  @GetMapping("/ships/{shipId}")
  @Operation(summary = "List the loadouts of one of the caller's ships.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The ship's loadouts, oldest first."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship.")
  })
  public ShipLoadoutsDto listShipLoadouts(@PathVariable UUID shipId, @CurrentUserId UUID userId) {
    return service.view(userId, shipId);
  }

  /**
   * Creates an empty loadout on one of the caller's ships.
   *
   * @param shipId the ship
   * @param request the name and the optional Erkul link
   * @param userId the caller, from the token
   * @return the stored loadout
   */
  @PostMapping("/ships/{shipId}")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create an empty loadout on one of the caller's ships.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The stored loadout; it is not active."),
    @ApiResponse(responseCode = "400", description = "The name or the Erkul link is refused."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship."),
    @ApiResponse(
        responseCode = "409",
        description =
            "LOADOUT_LIMIT_REACHED, LOADOUT_NAME_TAKEN or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutDto createLoadout(
      @PathVariable UUID shipId,
      @Valid @RequestBody LoadoutCreateRequest request,
      @CurrentUserId UUID userId) {
    return commands.create(userId, shipId, request);
  }

  /**
   * Marks a loadout of one of the caller's ships active, or leaves none active.
   *
   * @param shipId the ship
   * @param request the loadout to mark, or none, and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the ship's mark after the write
   */
  @PutMapping("/ships/{shipId}/active")
  @Operation(
      summary = "Mark a loadout of one of the caller's ships active, or leave none active.",
      description =
          "Active means fitted in the game. Guarded by the ship's activeVersion only; without an"
              + " active loadout the default one counts.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The ship's mark after the write."),
    @ApiResponse(
        responseCode = "404",
        description = "The caller has no such ship, or the ship no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "Stale activeVersion or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public ActiveLoadoutDto changeActiveLoadout(
      @PathVariable UUID shipId,
      @Valid @RequestBody ActiveLoadoutRequest request,
      @CurrentUserId UUID userId) {
    return commands.changeActive(userId, shipId, request);
  }

  /**
   * Copies one of the caller's loadouts onto the same ship.
   *
   * @param loadoutId the loadout to copy
   * @param request the copy's name
   * @param userId the caller, from the token
   * @return the stored copy
   */
  @PostMapping("/{loadoutId}/copies")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Copy one of the caller's loadouts onto the same ship.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The stored copy; it is not active."),
    @ApiResponse(responseCode = "400", description = "The name is refused."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description =
            "LOADOUT_LIMIT_REACHED, LOADOUT_NAME_TAKEN or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutDto copyLoadout(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutCopyRequest request,
      @CurrentUserId UUID userId) {
    return commands.copy(userId, loadoutId, request, NotesAccess.GRANTED).loadout();
  }

  /**
   * Changes the name and the Erkul link of one of the caller's loadouts.
   *
   * @param loadoutId the loadout
   * @param request the name, the link and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the loadout as it is after the change
   */
  @PutMapping("/{loadoutId}/label")
  @Operation(
      summary = "Change the name and the Erkul link of one of the caller's loadouts.",
      description = "Guarded by the loadout's labelVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout as it is after the change."),
    @ApiResponse(responseCode = "400", description = "The name or the Erkul link is refused."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "Stale labelVersion, LOADOUT_NAME_TAKEN or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutDto changeLoadoutLabel(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutLabelRequest request,
      @CurrentUserId UUID userId) {
    return commands.changeLabel(userId, loadoutId, request);
  }

  /**
   * Reads what one of the caller's loadouts sets.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   * @return the slots the member set, the paint and their counter
   */
  @GetMapping("/{loadoutId}/equipment")
  @Operation(summary = "Read the slots and the paint one of the caller's loadouts sets.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "The slots the member set; every other slot follows the default loadout."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout.")
  })
  public LoadoutEquipmentDto readLoadoutEquipment(
      @PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    return equipment.view(userId, loadoutId);
  }

  /**
   * Reads one of the caller's loadouts against the current Build.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   * @return every slot with the part that counts and where it comes from
   */
  @GetMapping("/{loadoutId}/resolved")
  @Operation(
      summary = "Read one of the caller's loadouts slot by slot against the current Build.",
      description =
          "Each slot with the part that counts, where it comes from and, for an entry that no"
              + " longer holds, the factory part standing in. Entries whose slot is gone are"
              + " listed apart. Nothing is written.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The resolved loadout."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout.")
  })
  public LoadoutViewDto readResolvedLoadout(
      @PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    return views.view(userId, loadoutId);
  }

  /**
   * Resolves some slots of one of the caller's ships against the current Build.
   *
   * @param shipId the ship
   * @param request the slots, the paint and the weapon assignments, unsaved ones included
   * @param userId the caller, from the token
   * @return every slot with the part that counts and where it comes from
   */
  @PostMapping("/ships/{shipId}/preview")
  @Operation(
      summary = "Read some slots of an own ship against the current Build.",
      description =
          "Writes nothing. Without a slot it is the default loadout. An entry that does not hold is"
              + " marked, and the factory part stands in.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The resolved slots."),
    @ApiResponse(
        responseCode = "400",
        description = "LOADOUT_SLOT_NAMED_TWICE, LOADOUT_ITEM_UNKNOWN or a refused quality."),
    @ApiResponse(responseCode = "404", description = "The caller has no such ship.")
  })
  public LoadoutPreviewDto previewLoadout(
      @PathVariable UUID shipId,
      @Valid @RequestBody LoadoutPreviewRequest request,
      @CurrentUserId UUID userId) {
    return views.preview(userId, shipId, request);
  }

  /**
   * Replaces what one of the caller's loadouts sets.
   *
   * @param loadoutId the loadout
   * @param request every slot the member sets, the paint and the counter the caller last saw
   * @param userId the caller, from the token
   * @return what the loadout sets after the save
   */
  @PutMapping("/{loadoutId}/equipment")
  @Operation(
      summary = "Replace the slots and the paint one of the caller's loadouts sets.",
      description =
          "A slot that is not named follows the default loadout; one without an item is left"
              + " empty. Only new and changed entries are judged by the fit rule. Guarded by the"
              + " loadout's equipmentVersion only.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "What the loadout sets after the save."),
    @ApiResponse(
        responseCode = "400",
        description =
            "With the slots: LOADOUT_SLOT_NAMED_TWICE, LOADOUT_SLOT_NOT_SETTABLE,"
                + " LOADOUT_PART_DOES_NOT_FIT, LOADOUT_ITEM_RETIRED, LOADOUT_ITEM_UNKNOWN,"
                + " LOADOUT_ACQUISITION_NOT_ALLOWED, LOADOUT_BLUEPRINT_NOT_OF_PART,"
                + " LOADOUT_BLUEPRINT_NOT_NAMED, LOADOUT_QUALITY_NOT_ALLOWED or"
                + " LOADOUT_SLOT_NOT_ASSIGNABLE. Without: LOADOUT_PAINT_NOT_OF_SHIP_TYPE."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "Stale equipmentVersion or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutEquipmentDto changeLoadoutEquipment(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutEquipmentRequest request,
      @CurrentUserId UUID userId) {
    return commands.saveEquipment(userId, loadoutId, request);
  }

  /**
   * Deletes one of the caller's loadouts.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   */
  @DeleteMapping("/{loadoutId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete one of the caller's loadouts.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The loadout was deleted."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout.")
  })
  public void deleteLoadout(@PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    commands.delete(userId, loadoutId);
  }
}
