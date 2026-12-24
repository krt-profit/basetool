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
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeDataJob;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Typed backend client of the trade-route domain, over {@link BackendApiClient}. */
@Service
@RequiredArgsConstructor
public class TradeRouteBackendClient {

  private static final String STATE = "/api/v1/trade-routes/state";
  private static final String SETTINGS = "/api/v1/trade-routes/admin/settings";
  private static final String JOBS = "/api/v1/trade-routes/admin/jobs";

  private static final ParameterizedTypeReference<List<TradeDataJob>> JOB_LIST =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads whether the route tool is switched on; members may ask whatever the switch.
   *
   * @return the state, or {@code null} when the backend sent no body
   */
  @Nullable
  public TradeRouteStateResponse state() {
    return backendApiClient.get(STATE, TradeRouteStateResponse.class);
  }

  /**
   * Reads the switch of the route tool with its version, for the admin page.
   *
   * @return the switch and its version, or {@code null} when the backend sent no body
   */
  @Nullable
  public TradeRouteSettingsResponse settings() {
    return backendApiClient.get(SETTINGS, TradeRouteSettingsResponse.class);
  }

  /**
   * Sets the switch of the route tool.
   *
   * @param request the switch and the version the page last saw
   * @return the stored switch and its new version
   */
  public TradeRouteSettingsResponse updateSettings(
      @NotNull TradeRouteSettingsUpdateRequest request) {
    return backendApiClient.put(SETTINGS, request, TradeRouteSettingsResponse.class);
  }

  /**
   * Reads the scheduled jobs that keep the route data current.
   *
   * @return the jobs with their last run, empty when the backend sent no body
   */
  @NotNull
  public List<TradeDataJob> dataJobs() {
    List<TradeDataJob> jobs = backendApiClient.get(JOBS, JOB_LIST);
    return jobs == null ? List.of() : jobs;
  }
}
