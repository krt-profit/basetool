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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;
import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.withBackendStatus;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.P4kCorrectionBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionChangeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionCreateRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * JSON proxy of the corrections list of the {@code /admin/p4k-corrections} page (REQ-P4K-108): the
 * page lists, filters, creates, changes and lifts P4K corrections in place through {@code
 * krtFetch}. Every route needs {@code CATALOGUE_CORRECT} or Admin.
 */
@RestController
@RequestMapping("/admin/p4k-corrections/corrections")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
public class AdminP4kCorrectionRelayController {

  /** The rows of one list page. */
  private static final int PAGE_SIZE = 25;

  /** Relays the corrections. */
  private final P4kCorrectionBackendClient correctionClient;

  /**
   * Reads one page of the live or the lifted corrections, narrowed by every filter given.
   *
   * @param lifted {@code true} for the lifted corrections, else the live ones
   * @param source {@code CURATOR}, {@code SCMDB} or empty for both
   * @param kind the kind, or empty for every kind
   * @param recordGuid the record GUID, or {@code null} for every record
   * @param fieldPath the exact field path, or empty for every path
   * @param page zero-based page index
   * @return the page of corrections
   */
  @GetMapping
  @Nullable
  public PageResponse<P4kCorrectionDto> corrections(
      @RequestParam(defaultValue = "false") boolean lifted,
      @RequestParam(required = false) @Nullable String source,
      @RequestParam(required = false) @Nullable String kind,
      @RequestParam(required = false) @Nullable UUID recordGuid,
      @RequestParam(required = false) @Nullable String fieldPath,
      @RequestParam(defaultValue = "0") int page) {
    P4kCorrectionBackendClient.Filter filter =
        new P4kCorrectionBackendClient.Filter(lifted, source, kind, recordGuid, fieldPath);
    return withBackendStatus(() -> correctionClient.page(filter, page, PAGE_SIZE));
  }

  /**
   * Reads one correction with its reason history.
   *
   * @param id the correction
   * @return the correction
   */
  @GetMapping("/{id}")
  @Nullable
  public P4kCorrectionDto correction(@PathVariable("id") @NotNull UUID id) {
    return withBackendStatus(() -> correctionClient.get(id));
  }

  /**
   * Creates a curator's correction; the backend's {@code 400} and {@code 409} are relayed as its
   * problem.
   *
   * @param request the address, value, reasons and evidence
   * @return {@code 201} with the new correction, or the backend's refusal
   */
  @PostMapping
  @NotNull
  public ResponseEntity<Object> create(
      @RequestBody @Valid @NotNull P4kCorrectionCreateRequest request) {
    return relay(
        log,
        "P4K correction create",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(correctionClient.create(request)));
  }

  /**
   * Changes a live curator's correction; a stale version is relayed as the backend's {@code 409}.
   *
   * @param id the correction
   * @param request the new value, reasons and evidence and the version the curator saw
   * @return the changed correction, or the backend's refusal
   */
  @PutMapping("/{id}")
  @NotNull
  public ResponseEntity<Object> change(
      @PathVariable("id") @NotNull UUID id,
      @RequestBody @Valid @NotNull P4kCorrectionChangeRequest request) {
    return relay(
        log,
        "P4K correction change",
        () -> ResponseEntity.ok(correctionClient.change(id, request)));
  }

  /**
   * Lifts a live curator's correction; a stale version is relayed as the backend's {@code 409}.
   *
   * @param id the correction
   * @param version the version the curator saw
   * @return the lifted correction, or the backend's refusal
   */
  @DeleteMapping("/{id}")
  @NotNull
  public ResponseEntity<Object> lift(
      @PathVariable("id") @NotNull UUID id, @RequestParam("version") long version) {
    return relay(
        log, "P4K correction lift", () -> ResponseEntity.ok(correctionClient.lift(id, version)));
  }
}
