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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOrgUnitResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipBulkOriginResultDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrgUnitRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrigin;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipRequestDto;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Frontend proxy of the admin member hangar's writes: add, edit and delete a ship of one member
 * (REQ-HANGAR-011), edit a loaner's location and fitted mark (REQ-HANGAR-042), hide and show
 * loaners, one at a time and for a selection (REQ-HANGAR-044), change the org unit of one or
 * several of its ships (REQ-HANGAR-012) and the origin of several (REQ-HANGAR-018), each through
 * the backend's admin hangar paths and ending in an in-place list swap.
 */
@Slf4j
@RestController
@RequestMapping("/admin/members/{userId}/hangar")
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class MemberHangarShipProxyController {

  /** Sends the ship writes to the member's admin paths. */
  private final HangarBackendClient hangarClient;

  /**
   * Adds a ship to the member's hangar; the owner picker's unit is passed on, the version never.
   *
   * @param userId the member
   * @param request the ship payload as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} on a missing required
   *     field or origin, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/add", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> addShip(
      @PathVariable @NotNull UUID userId, @RequestBody @Nullable ShipRequestDto request) {
    ShipOrigin origin = request == null ? null : ShipOrigin.choiceOf(request.origin());
    if (isIncomplete(request) || origin == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "add member ship (ajax)",
        () -> {
          hangarClient.createMemberShip(
              userId,
              new ShipRequestDto(
                  request.name(),
                  request.shipTypeId(),
                  request.insurance(),
                  request.locationId(),
                  request.fitted(),
                  null,
                  request.owningOrgUnitId(),
                  origin.name()));
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Updates a ship of the member's hangar with the last-seen version; the org unit is not changed.
   *
   * @param userId the member
   * @param shipId the ship
   * @param request the ship payload as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} on a missing required
   *     field, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{shipId}/update", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> updateShip(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID shipId,
      @RequestBody @Nullable ShipRequestDto request) {
    if (isIncomplete(request)) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "update member ship (ajax)",
        () -> {
          hangarClient.updateMemberShip(
              userId,
              shipId,
              new ShipRequestDto(
                  request.name(),
                  request.shipTypeId(),
                  request.insurance(),
                  request.locationId(),
                  request.fitted(),
                  request.version(),
                  null,
                  ShipOrigin.nameOf(ShipOrigin.choiceOf(request.origin()))));
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Changes the location and the fitted mark of the member's loaner with the last-seen version
   * (REQ-HANGAR-042); the member is told by the backend.
   *
   * @param userId the member
   * @param loanerId the loaner
   * @param request the new location and fitted mark and the version as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} without a version, or
   *     the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/loaners/{loanerId}/update", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> updateLoaner(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID loanerId,
      @RequestBody @Nullable LoanerRequestDto request) {
    if (request == null || request.version() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "update member loaner (ajax)",
        () -> {
          hangarClient.updateMemberLoaner(userId, loanerId, request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Hides or shows the member's loaner (REQ-HANGAR-044); the member is told by the backend.
   *
   * @param userId the member
   * @param loanerId the loaner
   * @param request whether to hide or show it, as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} without the flag, or
   *     the relayed backend {@code problem+json}
   */
  @PostMapping(
      value = "/loaners/{loanerId}/visibility",
      headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> changeLoanerVisibility(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID loanerId,
      @RequestBody @Nullable LoanerVisibilityRequestDto request) {
    if (request == null || request.hidden() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "change member loaner visibility (ajax)",
        () -> {
          hangarClient.setMemberLoanerVisibility(userId, loanerId, request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Hides or shows the loaners of a selection of the member's hangar entries (REQ-HANGAR-044); the
   * member is told once by the backend.
   *
   * @param userId the member
   * @param request the selected entries and whether to hide or show their loaners, as JSON
   * @return {@code 200} with the changed and skipped counts, {@code 422} with code {@code
   *     VALIDATION} for an empty selection or without the flag, or the relayed backend {@code
   *     problem+json}
   */
  @PostMapping(value = "/loaners/bulk-visibility", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> bulkChangeLoanerVisibility(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Nullable LoanerBulkVisibilityRequestDto request) {
    if (LoanerVisibilityRequests.isIncomplete(request)) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "bulk change member loaner visibility (ajax)",
        () ->
            ResponseEntity.ok(
                LoanerVisibilityRequests.orNone(
                    hangarClient.bulkSetMemberLoanerVisibility(userId, request))));
  }

  /**
   * Deletes a ship of the member's hangar.
   *
   * @param userId the member
   * @param shipId the ship
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{shipId}/delete", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> deleteShip(
      @PathVariable @NotNull UUID userId, @PathVariable @NotNull UUID shipId) {
    return relay(
        log,
        "delete member ship (ajax)",
        () -> {
          hangarClient.deleteMemberShip(userId, shipId);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Changes the owning org unit of the member's ship to one of the member's units or none
   * (REQ-HANGAR-012).
   *
   * @param userId the member
   * @param shipId the ship
   * @param request the new org unit, or none, and the last-seen unit counter
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} without a unit
   *     counter, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{shipId}/org-unit", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> changeShipOrgUnit(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID shipId,
      @RequestBody @Nullable ShipOrgUnitRequestDto request) {
    if (request == null || request.owningOrgUnitVersion() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "change member ship org unit (ajax)",
        () -> {
          hangarClient.changeMemberShipOrgUnit(userId, shipId, request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Changes the owning org unit of a selection of the member's ships (REQ-HANGAR-012).
   *
   * @param userId the member
   * @param request the selected ships and the new org unit, or none
   * @return {@code 200} with the changed and skipped counts, {@code 422} with code {@code
   *     VALIDATION} for an empty selection, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/bulk-org-unit", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> bulkChangeShipOrgUnit(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Nullable ShipBulkOrgUnitRequestDto request) {
    if (request == null || request.shipIds() == null || request.shipIds().isEmpty()) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "bulk change member ship org unit (ajax)",
        () -> {
          ShipBulkOrgUnitResultDto result =
              hangarClient.bulkChangeMemberShipOrgUnit(userId, request);
          return ResponseEntity.ok(result != null ? result : new ShipBulkOrgUnitResultDto(0, 0));
        });
  }

  /**
   * Marks a selection of the member's ships as pledged or bought in-game (REQ-HANGAR-018).
   *
   * @param userId the member
   * @param request the selected ships and the origin
   * @return {@code 200} with the changed and skipped counts, {@code 422} with code {@code
   *     VALIDATION} for an empty selection or an origin other than {@code PLEDGE} or {@code
   *     IN_GAME}, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/bulk-origin", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> bulkChangeShipOrigin(
      @PathVariable @NotNull UUID userId, @RequestBody @Nullable ShipBulkOriginRequestDto request) {
    ShipBulkOriginRequestDto valid = BulkOriginRequests.validated(request);
    if (valid == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "bulk change member ship origin (ajax)",
        () -> {
          ShipBulkOriginResultDto result = hangarClient.bulkChangeMemberShipOrigin(userId, valid);
          return ResponseEntity.ok(result != null ? result : new ShipBulkOriginResultDto(0, 0));
        });
  }

  /**
   * Tells whether a ship payload lacks a field the backend requires.
   *
   * @param request the payload, or {@code null}
   * @return {@code true} without a payload, a ship type or an insurance value
   */
  @Contract("null -> true")
  private static boolean isIncomplete(@Nullable ShipRequestDto request) {
    return request == null
        || request.shipTypeId() == null
        || request.insurance() == null
        || request.insurance().isBlank();
  }
}
