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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisableDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisableRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbStateDto;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The scmdb correction set for curators (REQ-P4K-097, REQ-P4K-099): its state, a read on demand,
 * and the disabled scmdb addresses. Every route needs {@code CATALOGUE_CORRECT}.
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/import/p4k/scmdb")
@RequiredArgsConstructor
@Tag(name = "Admin - P4K Import")
@SecurityRequirement(name = "bearer-jwt")
public class AdminP4kScmdbController {

  private final ScmdbService scmdbService;

  /**
   * Reads the state of the scmdb set and the disabled addresses.
   *
   * @return the state
   */
  @GetMapping
  @Operation(summary = "Read the state of the scmdb correction set and the disabled addresses.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The state."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ScmdbStateDto state() {
    return scmdbService.state();
  }

  /**
   * Reads scmdb's set for the last applied build now.
   *
   * @return the state after the read
   */
  @PostMapping("/read")
  @Operation(summary = "Read scmdb's correction set for the last applied LIVE build now.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "The state after the read; a failed read shows as its outcome."),
    @ApiResponse(responseCode = "400", description = "No P4K import has been applied."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "409", description = "An import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ScmdbStateDto read() {
    return scmdbService.readNow();
  }

  /**
   * Disables the address of a live scmdb correction and lifts the correction.
   *
   * @param request the correction, the version the curator saw and the reason
   * @param curatorId the curator
   * @return the disable
   */
  @PostMapping("/disables")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Disable the address of a live scmdb correction from now on.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The disable."),
    @ApiResponse(
        responseCode = "400",
        description = "The correction is lifted or a curator's, or the reason is not one line."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No correction with the given id."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The correction changed since it was read, the address is disabled already, or an"
                + " import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ScmdbDisableDto disable(
      @RequestBody @Valid ScmdbDisableRequest request, @CurrentUserId UUID curatorId) {
    return scmdbService.disable(request, curatorId);
  }

  /**
   * Enables a disabled scmdb address: the next APPLY makes its scmdb correction again.
   *
   * @param id the disable
   * @param version the version the curator saw
   */
  @DeleteMapping("/disables/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Enable a disabled scmdb address from the next APPLY on.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The address is enabled."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No disable with the given id."),
    @ApiResponse(
        responseCode = "409",
        description = "The disable changed since it was read, or an import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public void enable(@PathVariable("id") UUID id, @RequestParam long version) {
    scmdbService.enable(id, version);
  }
}
