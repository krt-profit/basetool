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

import de.greluc.krt.profit.basetool.frontend.catalogue.client.P4kScmdbBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbDisableRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbStateDto;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * JSON proxy of the scmdb panel of the {@code /admin/p4k-corrections} page (REQ-P4K-097,
 * REQ-P4K-099); the panel swaps its state, corrections and disables in place through {@code
 * krtFetch}.
 */
@RestController
@RequestMapping("/admin/p4k-corrections/scmdb")
@RequiredArgsConstructor
@Slf4j
public class AdminP4kScmdbRelayController {

  /** Relays the scmdb state, reads, disables and enables. */
  private final P4kScmdbBackendClient scmdbClient;

  /**
   * Reads the applied scmdb set, the last read, the live scmdb corrections and the disables.
   *
   * @return the state, or {@code null} when the backend sent no body
   */
  @GetMapping
  @Nullable
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ScmdbStateDto state() {
    return withBackendStatus(scmdbClient::state);
  }

  /**
   * Reads scmdb's correction set for the build of the last applied P4K import now; the backend's
   * {@code 400} (no applied import) and {@code 409} (an import or a read is running) are relayed as
   * its problem.
   *
   * @return the state after the read, or the backend's refusal
   */
  @PostMapping("/read")
  @NotNull
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ResponseEntity<Object> read() {
    return relay(log, "scmdb read", () -> ResponseEntity.ok(scmdbClient.read()));
  }

  /**
   * Disables the address of a live scmdb correction with a one-line reason, which lifts the
   * correction at once; a stale version is relayed as the backend's {@code 409} problem.
   *
   * @param request the correction, the version the curator saw and the reason
   * @return {@code 201} with the new disable, or the backend's refusal
   */
  @PostMapping("/disables")
  @NotNull
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ResponseEntity<Object> disable(@RequestBody @Valid @NotNull ScmdbDisableRequest request) {
    return relay(
        log,
        "scmdb address disable",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(scmdbClient.disable(request)));
  }

  /**
   * Enables a disabled scmdb address again, so the next APPLY remakes its correction; a stale
   * version is relayed as the backend's {@code 409} problem.
   *
   * @param id the disable
   * @param version the disable version the curator saw
   * @return {@code 204}, or the backend's refusal
   */
  @DeleteMapping("/disables/{id}")
  @NotNull
  @PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
  public ResponseEntity<Object> enable(
      @PathVariable("id") @NotNull UUID id, @RequestParam("version") long version) {
    return relay(
        log,
        "scmdb address enable",
        () -> {
          scmdbClient.enable(id, version);
          return ResponseEntity.noContent().build();
        });
  }
}
