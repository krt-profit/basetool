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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.StopRatingBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RatingObject;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatingRequest;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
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

/** Relays the members' reports about stops (REQ-TRADE-115). The backend checks. */
@Slf4j
@RestController
@RequestMapping("/api/proxy/trade-routes/ratings")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class StopRatingProxyController {

  private final StopRatingBackendClient ratings;

  /**
   * Reads the aggregates with the member's newest reports.
   *
   * @param terminalId the terminals whose availability is read as well
   * @return the aggregates, or the backend's failure
   */
  @GetMapping
  @NotNull
  public ResponseEntity<Object> ratings(
      @RequestParam(defaultValue = "") @NotNull Set<UUID> terminalId) {
    return read("Reading the stop ratings", () -> ratings.ratings(terminalId));
  }

  /**
   * Reports what the member observed.
   *
   * @param request the object and the value
   * @return 204, or the backend's refusal
   */
  @PostMapping
  @NotNull
  public ResponseEntity<Object> report(@RequestBody @NotNull StopRatingRequest request) {
    return relay(
        log,
        "Reporting a stop",
        () -> {
          ratings.report(request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Lists the member's own counting reports.
   *
   * @return the reports, or the backend's failure
   */
  @GetMapping("/mine")
  @NotNull
  public ResponseEntity<Object> own() {
    return read("Reading the own stop ratings", ratings::own);
  }

  /**
   * Deletes one of the member's reports.
   *
   * @param reportId the report
   * @return 204, or the backend's failure
   */
  @DeleteMapping("/mine/{reportId}")
  @NotNull
  public ResponseEntity<Object> delete(@PathVariable @NotNull UUID reportId) {
    return relay(
        log,
        "Deleting an own stop rating",
        () -> {
          ratings.delete(reportId);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Removes every report about one object.
   *
   * @param object the object
   * @return how many were removed, or the backend's failure
   */
  @PostMapping("/reset")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  @NotNull
  public ResponseEntity<Object> reset(@RequestBody @NotNull RatingObject object) {
    return read("Resetting stop ratings", () -> ratings.reset(object));
  }

  @NotNull
  private static ResponseEntity<Object> read(
      @NotNull String operation, @NotNull Supplier<Object> call) {
    return relay(
        log,
        operation,
        () -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(call.get()));
  }
}
