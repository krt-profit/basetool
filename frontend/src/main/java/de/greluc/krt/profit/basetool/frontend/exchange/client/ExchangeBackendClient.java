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

package de.greluc.krt.profit.basetool.frontend.exchange.client;

import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeResultDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitch;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitchDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeAreaSwitchUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoInstallationDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoPreviewDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRunDetailDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeBulkUndoRunDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientCreateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientStatusRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientUsageDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeSettingsDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.NameWithholdingRequest;
import de.greluc.krt.profit.basetool.frontend.exchange.model.NameWithholdingResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the exchange domain: the admin client registry, the global switch, the
 * area switches, the bulk undo runs and the member's connected apps (REQ-XCH-003, REQ-XCH-008,
 * REQ-XCH-021, REQ-XCH-034, REQ-BXCH-006, REQ-OXCH-009), over {@link BackendApiClient} (plan §5.9,
 * ADR-0032).
 */
@Service
@RequiredArgsConstructor
public class ExchangeBackendClient {

  /** The backend's registry endpoints. */
  private static final String CLIENTS = "/api/v1/connected-apps/admin/clients";

  /** The backend's global switch endpoint. */
  private static final String SETTINGS = "/api/v1/connected-apps/admin/settings";

  /** The backend's endpoint of an area switch, named by its path segment. */
  private static final String AREA_SWITCH = SETTINGS + "/{area}";

  /** The backend's bulk undo runs. */
  private static final String UNDO_RUNS = "/api/v1/connected-apps/admin/undo-runs";

  /** The backend's connected-apps endpoints. */
  private static final String CONNECTED_APPS = "/api/v1/connected-apps";

  /** The backend's name-withholding setting of the member. */
  private static final String NAME_WITHHOLDING = "/api/v1/connected-apps/name-withholding";

  /** The backend's mass-change endpoints. */
  private static final String MASS_CHANGES = "/api/v1/connected-apps/mass-changes/";

  /**
   * How long a mass-change preview or confirmation may take: the gateway's relay timeout for the
   * same change set, which may hold up to 500 ops (REQ-XCH-021, REQ-XCH-023).
   */
  static final Duration MASS_CHANGE_RESPONSE_BUDGET = Duration.ofSeconds(30);

  private static final ParameterizedTypeReference<List<ExchangeClientDto>> CLIENT_LIST =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<ExchangeClientUsageDto>> USAGE_LIST =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<ExchangeBulkUndoRunDto>> RUN_LIST =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<ExchangeBulkUndoInstallationDto>>
      INSTALLATION_LIST = new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<ConnectedAppDto>> CONNECTED_APP_LIST =
      new ParameterizedTypeReference<>() {};

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads whether the caller withholds their name from connected applications (REQ-XCH-044).
   *
   * @return the choice with its version, or {@code null} when the backend sent no body
   */
  @Nullable
  public NameWithholdingResponse nameWithholding() {
    return backendApiClient.get(NAME_WITHHOLDING, NameWithholdingResponse.class);
  }

  /**
   * Saves whether the caller withholds their name from connected applications (REQ-XCH-044).
   *
   * @param update the new choice and the version the caller last read
   * @return the persisted choice with its new version, or {@code null} when the backend sent no
   *     body
   */
  @Nullable
  public NameWithholdingResponse updateNameWithholding(@NotNull NameWithholdingRequest update) {
    return backendApiClient.put(NAME_WITHHOLDING, update, NameWithholdingResponse.class);
  }

  /**
   * Lists the registered exchange clients.
   *
   * @return the registry, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<ExchangeClientDto> clients() {
    return backendApiClient.get(CLIENTS, CLIENT_LIST);
  }

  /**
   * Reads one registered client.
   *
   * @param id the registry id
   * @return the client, or {@code null} when the backend sent no body
   */
  @Nullable
  public ExchangeClientDto client(@NotNull UUID id) {
    return backendApiClient.get(CLIENTS + "/{id}", ExchangeClientDto.class, id);
  }

  /**
   * Registers a client.
   *
   * @param request the new client
   * @return the registered client
   */
  @Nullable
  public ExchangeClientDto createClient(@NotNull ExchangeClientCreateRequest request) {
    return backendApiClient.post(CLIENTS, request, ExchangeClientDto.class);
  }

  /**
   * Edits a client, carrying the optimistic-lock version in the request.
   *
   * @param id the registry id
   * @param request the edited client
   * @return the edited client
   */
  @Nullable
  public ExchangeClientDto updateClient(
      @NotNull UUID id, @NotNull ExchangeClientUpdateRequest request) {
    return backendApiClient.put(CLIENTS + "/{id}", request, ExchangeClientDto.class, id);
  }

  /**
   * Suspends a client, which the gateway refuses from then on.
   *
   * @param id the registry id
   * @param request the version the admin last saw
   * @return the suspended client
   */
  @Nullable
  public ExchangeClientDto suspendClient(
      @NotNull UUID id, @NotNull ExchangeClientStatusRequest request) {
    return backendApiClient.post(CLIENTS + "/{id}/suspend", request, ExchangeClientDto.class, id);
  }

  /**
   * Activates a suspended client.
   *
   * @param id the registry id
   * @param request the version the admin last saw
   * @return the activated client
   */
  @Nullable
  public ExchangeClientDto activateClient(
      @NotNull UUID id, @NotNull ExchangeClientStatusRequest request) {
    return backendApiClient.post(CLIENTS + "/{id}/activate", request, ExchangeClientDto.class, id);
  }

  /**
   * Reads how widely each client is in use.
   *
   * @return one usage row per client, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<ExchangeClientUsageDto> usage() {
    return backendApiClient.get(CLIENTS + "/usage", USAGE_LIST);
  }

  /**
   * Reads the global exchange switch.
   *
   * @return the switch, or {@code null} when the backend sent no body
   */
  @Nullable
  public ExchangeSettingsDto settings() {
    return backendApiClient.get(SETTINGS, ExchangeSettingsDto.class);
  }

  /**
   * Turns the global exchange switch on or off.
   *
   * @param request the new state and the version the admin last saw
   * @return the switch
   */
  @Nullable
  public ExchangeSettingsDto updateSettings(@NotNull ExchangeSettingsUpdateRequest request) {
    return backendApiClient.put(SETTINGS, request, ExchangeSettingsDto.class);
  }

  /**
   * Reads one area switch of the exchange (REQ-BXCH-006, REQ-OXCH-009).
   *
   * @param area the area switch
   * @return the switch with its own version, or {@code null} when the backend sent no body
   */
  @Nullable
  public ExchangeAreaSwitchDto areaSwitch(@NotNull ExchangeAreaSwitch area) {
    return backendApiClient.get(AREA_SWITCH, ExchangeAreaSwitchDto.class, area.getSegment());
  }

  /**
   * Turns one area switch of the exchange on or off (REQ-BXCH-006, REQ-OXCH-009).
   *
   * @param area the area switch
   * @param request the new state and the switch's version the admin last saw
   * @return the switch
   */
  @Nullable
  public ExchangeAreaSwitchDto updateAreaSwitch(
      @NotNull ExchangeAreaSwitch area, @NotNull ExchangeAreaSwitchUpdateRequest request) {
    return backendApiClient.put(
        AREA_SWITCH, request, ExchangeAreaSwitchDto.class, area.getSegment());
  }

  /**
   * Counts the members and entries a bulk undo of the client would reach; writes nothing.
   *
   * @param id the registry id
   * @param request the scope
   * @return the counts
   */
  @Nullable
  public ExchangeBulkUndoPreviewDto previewUndo(
      @NotNull UUID id, @NotNull ExchangeBulkUndoRequest request) {
    return backendApiClient.post(
        CLIENTS + "/{id}/undo/preview", request, ExchangeBulkUndoPreviewDto.class, id);
  }

  /**
   * Suspends the client and starts undoing its writes for every member.
   *
   * @param id the registry id
   * @param request the scope
   * @return the started run
   */
  @Nullable
  public ExchangeBulkUndoRunDto startUndo(
      @NotNull UUID id, @NotNull ExchangeBulkUndoRequest request) {
    return backendApiClient.post(CLIENTS + "/{id}/undo", request, ExchangeBulkUndoRunDto.class, id);
  }

  /**
   * Lists the client's installations a bulk undo could be limited to.
   *
   * @param id the registry id
   * @param since the start of the span
   * @return the installations, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<ExchangeBulkUndoInstallationDto> undoInstallations(
      @NotNull UUID id, @NotNull Instant since) {
    return backendApiClient.get(
        CLIENTS + "/{id}/undo/installations?since={since}",
        INSTALLATION_LIST,
        id,
        since.toString());
  }

  /**
   * Lists the recent bulk undo runs, newest first.
   *
   * @return the runs, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<ExchangeBulkUndoRunDto> undoRuns() {
    return backendApiClient.get(UNDO_RUNS, RUN_LIST);
  }

  /**
   * Reads one bulk undo run with the entries it left alone.
   *
   * @param runId the run
   * @return the run, or {@code null} when the backend sent no body
   */
  @Nullable
  public ExchangeBulkUndoRunDetailDto undoRun(@NotNull UUID runId) {
    return backendApiClient.get(UNDO_RUNS + "/{runId}", ExchangeBulkUndoRunDetailDto.class, runId);
  }

  /**
   * Lists the clients connected to the caller's account with their installations.
   *
   * @return the connected apps, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<ConnectedAppDto> connectedApps() {
    return backendApiClient.get(CONNECTED_APPS, CONNECTED_APP_LIST);
  }

  /**
   * Disconnects a whole client for the caller.
   *
   * @param clientId the registry client id, already checked against the registry's shape
   */
  public void disconnectClient(@NotNull String clientId) {
    backendApiClient.delete(CONNECTED_APPS + "/{clientId}", Void.class, clientId);
  }

  /**
   * Marks one of the caller's new installations seen.
   *
   * @param installationId the installation
   */
  public void markInstallationSeen(@NotNull UUID installationId) {
    backendApiClient.post(
        CONNECTED_APPS + "/installations/{installationId}/seen", null, Void.class, installationId);
  }

  /**
   * Undoes the client's journaled changes since the selected time.
   *
   * @param clientId the registry client id, already checked against the registry's shape
   * @param request the point in time
   * @return the entries restored and skipped
   */
  @Nullable
  public ExchangeUndoResultDto undoClientWrites(
      @NotNull String clientId, @NotNull ExchangeUndoRequestDto request) {
    return backendApiClient.postWithin(
        CONNECTED_APPS + "/{clientId}/undo",
        request,
        ExchangeUndoResultDto.class,
        BackendApiClient.EDGE_RESPONSE_BUDGET,
        clientId);
  }

  /**
   * Disconnects one of the caller's installations.
   *
   * @param installationId the installation
   */
  public void disconnectInstallation(@NotNull UUID installationId) {
    backendApiClient.delete(
        CONNECTED_APPS + "/installations/{installationId}", Void.class, installationId);
  }

  /**
   * Previews a held-back change set without applying it.
   *
   * @param request the change set
   * @return what applying it would do
   */
  @Nullable
  public ConnectedAppMassChangeResultDto previewMassChange(
      @NotNull ConnectedAppMassChangeRequestDto request) {
    return backendApiClient.postWithin(
        MASS_CHANGES + "preview",
        request,
        ConnectedAppMassChangeResultDto.class,
        MASS_CHANGE_RESPONSE_BUDGET);
  }

  /**
   * Applies a held-back change set the caller confirmed.
   *
   * @param request the change set
   * @return what was applied
   */
  @Nullable
  public ConnectedAppMassChangeResultDto confirmMassChange(
      @NotNull ConnectedAppMassChangeRequestDto request) {
    return backendApiClient.postWithin(
        MASS_CHANGES + "confirm",
        request,
        ConnectedAppMassChangeResultDto.class,
        MASS_CHANGE_RESPONSE_BUDGET);
  }
}
