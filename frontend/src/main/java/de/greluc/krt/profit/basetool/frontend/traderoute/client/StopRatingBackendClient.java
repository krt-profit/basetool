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

package de.greluc.krt.profit.basetool.frontend.traderoute.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.OwnStopRating;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RatingObject;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatingRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatingResetResult;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatings;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Reads, makes and removes the members' reports about stops (REQ-TRADE-115, REQ-TRADE-129). */
@Service
@RequiredArgsConstructor
public class StopRatingBackendClient {

  private static final String RATINGS = "/api/v1/trade-routes/ratings";
  private static final String MINE = RATINGS + "/mine";

  private static final ParameterizedTypeReference<List<OwnStopRating>> OWN_LIST =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads the aggregates with the member's newest reports.
   *
   * @param terminalIds the terminals whose availability is read as well
   * @return the aggregates
   */
  public StopRatings ratings(@NotNull Set<UUID> terminalIds) {
    if (terminalIds.isEmpty()) {
      return backendApiClient.get(RATINGS, StopRatings.class);
    }
    return backendApiClient.get(
        RATINGS + "?terminalId={terminalIds}",
        StopRatings.class,
        terminalIds.stream().map(UUID::toString).sorted().collect(Collectors.joining(",")));
  }

  /**
   * Reports what the member observed.
   *
   * @param request the object and the value
   */
  public void report(@NotNull StopRatingRequest request) {
    backendApiClient.post(RATINGS, request, Void.class);
  }

  /**
   * Lists the member's own counting reports.
   *
   * @return the reports, the newest first
   */
  @NotNull
  public List<OwnStopRating> own() {
    List<OwnStopRating> reports = backendApiClient.get(MINE, OWN_LIST);
    return reports == null ? List.of() : reports;
  }

  /**
   * Deletes one of the member's reports.
   *
   * @param reportId the report
   */
  public void delete(@NotNull UUID reportId) {
    backendApiClient.delete(MINE + "/{reportId}", Void.class, reportId);
  }

  /**
   * Removes every report about one object.
   *
   * @param object the object
   * @return how many were removed
   */
  public StopRatingResetResult reset(@NotNull RatingObject object) {
    return backendApiClient.post(RATINGS + "/reset", object, StopRatingResetResult.class);
  }
}
