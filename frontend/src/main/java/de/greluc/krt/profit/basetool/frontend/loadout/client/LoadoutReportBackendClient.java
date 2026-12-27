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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutReportsCloseRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedShareDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedValue;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedValueDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharingBanDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueReportDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueReportsCloseRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of what administrators see of reports and sharing bans (REQ-LOADOUT-043). A
 * read answers {@code null} when the backend sent no body.
 */
@Service
@RequiredArgsConstructor
public class LoadoutReportBackendClient {

  private static final String SHARES = "/api/v1/loadouts/reported-shares";
  private static final String VALUES = "/api/v1/loadouts/reported-values";
  private static final String BANS = "/api/v1/loadouts/sharing-bans";
  private static final String PAGE = "?page={page}";

  private static final ParameterizedTypeReference<PageResponse<ReportedShareDto>> SHARE_PAGE =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<PageResponse<ReportedValueDto>> VALUE_PAGE =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<PageResponse<ValueReportDto>> REPORT_PAGE =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<PageResponse<SharingBanDto>> BAN_LIST =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Lists the shared loadouts with open reports.
   *
   * @param page the page, from 0
   * @return the loadouts, the longest waiting first
   */
  public @Nullable PageResponse<ReportedShareDto> shares(int page) {
    return backendApiClient.get(SHARES + PAGE, SHARE_PAGE, page);
  }

  /**
   * Lists the values with open reports.
   *
   * @param page the page, from 0
   * @return the values, the longest waiting first
   */
  public @Nullable PageResponse<ReportedValueDto> values(int page) {
    return backendApiClient.get(VALUES + PAGE, VALUE_PAGE, page);
  }

  /**
   * Lists the oldest open reports of one value.
   *
   * @param reported the value
   * @return the first page of its reports
   */
  public @Nullable PageResponse<ValueReportDto> reportsOf(@NotNull ReportedValue reported) {
    return backendApiClient.get(
        VALUES
            + "/reports?shipTypeId={shipTypeId}&value={value}&buildVersion={buildVersion}"
            + "&formulaVersion={formulaVersion}",
        REPORT_PAGE,
        reported.shipTypeId(),
        reported.value(),
        reported.buildVersion(),
        reported.formulaVersion());
  }

  /**
   * Lists the members banned from sharing.
   *
   * @param page the page, from 0
   * @return the bans
   */
  public @Nullable PageResponse<SharingBanDto> bans(int page) {
    return backendApiClient.get(BANS + PAGE, BAN_LIST, page);
  }

  /**
   * Closes the open reports of a shared loadout.
   *
   * @param loadoutId the loadout
   * @param request the outcome and how many reports the page showed
   */
  public void closeShare(@NotNull UUID loadoutId, @NotNull LoadoutReportsCloseRequest request) {
    backendApiClient.post(SHARES + "/{loadoutId}/close", request, Void.class, loadoutId);
  }

  /**
   * Closes the open reports of a value.
   *
   * @param request the value, the outcome and how many reports the page showed
   */
  public void closeValue(@NotNull ValueReportsCloseRequest request) {
    backendApiClient.post(VALUES + "/close", request, Void.class);
  }

  /**
   * Ends the share of a member's loadout.
   *
   * @param loadoutId the loadout
   */
  public void endShare(@NotNull UUID loadoutId) {
    backendApiClient.delete(SHARES + "/{loadoutId}/share", Void.class, loadoutId);
  }

  /**
   * Bans a member from sharing by code.
   *
   * @param memberId the member
   */
  public void ban(@NotNull UUID memberId) {
    backendApiClient.put(BANS + "/{memberId}", null, Void.class, memberId);
  }

  /**
   * Lifts a member's ban.
   *
   * @param memberId the member
   */
  public void lift(@NotNull UUID memberId) {
    backendApiClient.delete(BANS + "/{memberId}", Void.class, memberId);
  }
}
