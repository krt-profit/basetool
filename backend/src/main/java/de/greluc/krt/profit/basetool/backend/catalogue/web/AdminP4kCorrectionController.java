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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionChangeRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionCreateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionFilter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The curator's corrections of single P4K values (REQ-P4K-093): lists, reads, creates, changes and
 * lifts them; a correction takes effect on the next APPLY. Every route needs {@code
 * CATALOGUE_CORRECT} or Admin (REQ-SEC-095).
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/import/p4k/corrections")
@RequiredArgsConstructor
@Tag(name = "Admin - P4K Import")
@SecurityRequirement(name = "bearer-jwt")
public class AdminP4kCorrectionController {

  private final P4kCorrectionService correctionService;

  /**
   * Pages the live or the lifted corrections, narrowed by every filter that is given.
   *
   * @param lifted {@code true} for the lifted corrections, last lifted first; else the live ones,
   *     newest first
   * @param source the source to narrow to, or {@code null} for both
   * @param kind the kind to narrow to, or {@code null} for every kind
   * @param recordGuid the record GUID to narrow to, or {@code null} for every record
   * @param fieldPath the exact path to narrow to, or {@code null} for every path
   * @param page zero-based page index
   * @param size page size
   * @return the page of corrections
   */
  @GetMapping
  @Operation(summary = "List the live or the lifted P4K corrections, optionally filtered.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The corrections."),
    @ApiResponse(responseCode = "400", description = "A filter is no valid value."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public PageResponse<P4kCorrectionDto> corrections(
      @RequestParam(defaultValue = "false") boolean lifted,
      @RequestParam(required = false) @Nullable P4kCorrectionSource source,
      @RequestParam(required = false) @Nullable P4kKind kind,
      @RequestParam(required = false) @Nullable UUID recordGuid,
      @RequestParam(required = false) @Nullable String fieldPath,
      @RequestParam(required = false) @Nullable Integer page,
      @RequestParam(required = false) @Nullable Integer size) {
    P4kCorrectionFilter filter =
        new P4kCorrectionFilter(
            lifted,
            source,
            kind,
            recordGuid,
            fieldPath == null || fieldPath.isBlank() ? null : fieldPath.strip());
    return PageResponse.of(
        correctionService.page(filter, PaginationUtil.createUnsortedPageRequest(page, size)));
  }

  /**
   * Reads one correction with its reason history.
   *
   * @param id the correction
   * @return the correction
   */
  @GetMapping("/{id}")
  @Operation(summary = "Read one P4K correction with its reason history.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The correction."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No correction with the given id.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public P4kCorrectionDto correction(@PathVariable("id") UUID id) {
    return correctionService.get(id);
  }

  /**
   * Creates a correction of one P4K value.
   *
   * @param request the address, the corrected value, the reasons and the evidence
   * @param curatorId the curator
   * @return the new correction
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Correct one P4K value from the next APPLY on.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The new correction."),
    @ApiResponse(
        responseCode = "400",
        description =
            "The kind is not correctable, the path reaches no value, the value does not fit the"
                + " field, a reason is not one line, or the evidence is no http(s) link."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(
        responseCode = "409",
        description =
            "A curator's correction of the value is live, or an import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public P4kCorrectionDto create(
      @RequestBody @Valid P4kCorrectionCreateRequest request, @CurrentUserId UUID curatorId) {
    return correctionService.create(request, curatorId);
  }

  /**
   * Changes a live correction's value, reasons or evidence.
   *
   * @param id the correction
   * @param request the new value, reasons and evidence and the version the curator saw
   * @param curatorId the curator
   * @return the changed correction
   */
  @PutMapping("/{id}")
  @Operation(summary = "Change a live P4K correction.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The changed correction."),
    @ApiResponse(
        responseCode = "400",
        description =
            "The correction is lifted or the scmdb sync's, or a value is invalid as for a new"
                + " one."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No correction with the given id."),
    @ApiResponse(
        responseCode = "409",
        description = "The correction changed since it was read, or an import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public P4kCorrectionDto change(
      @PathVariable("id") UUID id,
      @RequestBody @Valid P4kCorrectionChangeRequest request,
      @CurrentUserId UUID curatorId) {
    return correctionService.change(id, request, curatorId);
  }

  /**
   * Lifts a live correction: the next APPLY imports the raw value again.
   *
   * @param id the correction
   * @param version the correction version the curator saw
   * @param curatorId the curator
   * @return the lifted correction
   */
  @DeleteMapping("/{id}")
  @Operation(summary = "Lift a live P4K correction from the next APPLY on.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The lifted correction."),
    @ApiResponse(
        responseCode = "400",
        description = "The correction is lifted already or the scmdb sync's."),
    @ApiResponse(responseCode = "403", description = "Caller does not hold CATALOGUE_CORRECT."),
    @ApiResponse(responseCode = "404", description = "No correction with the given id."),
    @ApiResponse(
        responseCode = "409",
        description = "The correction changed since it was read, or an import or sync is running.")
  })
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public P4kCorrectionDto lift(
      @PathVariable("id") UUID id, @RequestParam long version, @CurrentUserId UUID curatorId) {
    return correctionService.lift(id, version, curatorId);
  }
}
