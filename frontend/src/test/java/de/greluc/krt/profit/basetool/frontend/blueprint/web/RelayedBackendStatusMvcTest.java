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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.frontend.audit.client.AuditBackendClient;
import de.greluc.krt.profit.basetool.frontend.audit.web.AuditReportProxyController;
import de.greluc.krt.profit.basetool.frontend.bank.client.BankBackendClient;
import de.greluc.krt.profit.basetool.frontend.bank.client.OrgUnitBankRequestsBackendClient;
import de.greluc.krt.profit.basetool.frontend.bank.web.BankReportProxyController;
import de.greluc.krt.profit.basetool.frontend.bank.web.OrgUnitBankProxyController;
import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.web.AdminP4kImportPageController;
import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.web.HangarDeleteAllProxyController;
import de.greluc.krt.profit.basetool.frontend.hangar.web.HangarImportProxyController;
import de.greluc.krt.profit.basetool.frontend.identity.client.IdentityBackendClient;
import de.greluc.krt.profit.basetool.frontend.identity.web.DataExportProxyController;
import de.greluc.krt.profit.basetool.frontend.inventory.client.InventoryBackendClient;
import de.greluc.krt.profit.basetool.frontend.inventory.web.InventoryDeleteAllProxyController;
import de.greluc.krt.profit.basetool.frontend.joborder.client.JobOrderBackendClient;
import de.greluc.krt.profit.basetool.frontend.joborder.web.JobOrderHandoverReportProxyController;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.AppHttpProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.security.SessionGates;
import de.greluc.krt.profit.basetool.frontend.kernel.web.GlobalExceptionHandler;
import de.greluc.krt.profit.basetool.frontend.support.RealBackendApiClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.client.ClientAuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Tests that every proxy relay forwarding a backend refusal as a {@code ResponseStatusException}
 * answers with the backend's status, not {@code 500} (REQ-OBS-001).
 *
 * <p>Each relay runs in a standalone {@link MockMvc} with the real advice, against a {@link
 * MockWebServer} backend.
 */
class RelayedBackendStatusMvcTest {

  private static final String FROM = "2026-01-01T00:00:00Z";
  private static final String TO = "2026-02-01T00:00:00Z";

  private MockWebServer backend;
  private WebClient webClient;
  private ListAppender<ILoggingEvent> adviceLog;
  private Logger adviceLogger;
  private Logger clientLogger;

  @BeforeEach
  void setUp() throws Exception {
    backend = new MockWebServer();
    backend.start();
    webClient = WebClient.builder().baseUrl(backend.url("/").toString()).build();
    adviceLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    adviceLog = new ListAppender<>();
    adviceLog.start();
    adviceLogger.addAppender(adviceLog);
    clientLogger = (Logger) LoggerFactory.getLogger(BackendApiClient.class);
    clientLogger.addAppender(adviceLog);
  }

  @AfterEach
  void tearDown() throws Exception {
    adviceLogger.detachAppender(adviceLog);
    clientLogger.detachAppender(adviceLog);
    backend.shutdown();
  }

  /**
   * One row per relay call site: a name, the controller built around the test's {@link WebClient},
   * and the browser request that reaches the relay.
   *
   * @return the fourteen relay call sites
   */
  static Stream<Arguments> relays() {
    UUID id = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    return Stream.of(
        relay(
            "AdminP4kImportPageController#enqueuePreview",
            wc -> {
              BackendApiClient client = RealBackendApiClient.over(wc);
              return new AdminP4kImportPageController(
                  new CatalogueBackendClient(client), new CatalogueCacheEviction(client));
            },
            multipart("/admin/p4k-import/jobs").file(upload())),
        relay(
            "AdminPersonalBlueprintsPageController#previewImport",
            wc ->
                new AdminPersonalBlueprintsPageController(
                    new BlueprintBackendClient(RealBackendApiClient.mockExecutingOver(wc)),
                    new BlueprintExportUploadGate(new StaticMessageSource())),
            multipart("/admin/personal-blueprints/" + id + "/import/preview").file(upload())),
        relay(
            "AuditReportProxyController#downloadAuditLog",
            wc ->
                new AuditReportProxyController(
                    new AuditBackendClient(RealBackendApiClient.over(wc))),
            get("/api/proxy/audit/BANK/export").param("from", FROM).param("to", TO)),
        relay(
            "AuditReportProxyController#purgeAuditLog",
            wc ->
                new AuditReportProxyController(
                    new AuditBackendClient(RealBackendApiClient.over(wc))),
            delete("/api/proxy/audit/BANK").param("before", FROM)),
        relay(
            "BankReportProxyController#downloadStatement",
            wc ->
                new BankReportProxyController(new BankBackendClient(RealBackendApiClient.over(wc))),
            get("/api/proxy/bank/accounts/" + id + "/statement")
                .param("from", FROM)
                .param("to", TO)),
        relay(
            "DataExportProxyController#json",
            wc ->
                new DataExportProxyController(
                    new IdentityBackendClient(RealBackendApiClient.over(wc)), exportTimeouts()),
            get("/api/proxy/me/export/json")),
        relay(
            "HangarDeleteAllProxyController#deleteAllShips",
            wc ->
                new HangarDeleteAllProxyController(
                    new HangarBackendClient(RealBackendApiClient.over(wc))),
            delete("/hangar/ships/all")),
        relay(
            "HangarImportProxyController#importShips",
            wc ->
                new HangarImportProxyController(
                    new HangarBackendClient(RealBackendApiClient.over(wc)),
                    new StaticMessageSource()),
            multipart("/hangar/import/ships").file(upload())),
        relay(
            "InventoryDeleteAllProxyController#deleteAllGlobalInventory",
            wc ->
                new InventoryDeleteAllProxyController(
                    new InventoryBackendClient(RealBackendApiClient.over(wc))),
            delete("/inventory/all")),
        relay(
            "JobOrderHandoverReportProxyController#downloadHandoverReport",
            wc ->
                new JobOrderHandoverReportProxyController(
                    new JobOrderBackendClient(RealBackendApiClient.over(wc))),
            get("/api/v1/orders/" + id + "/handovers/" + other + "/report")),
        relay(
            "JobOrderHandoverReportProxyController#downloadItemHandoverReport",
            wc ->
                new JobOrderHandoverReportProxyController(
                    new JobOrderBackendClient(RealBackendApiClient.over(wc))),
            get("/api/v1/orders/" + id + "/item-handovers/" + other + "/report")),
        relay(
            "JobOrderHandoverReportProxyController#previewHandoverReport",
            wc ->
                new JobOrderHandoverReportProxyController(
                    new JobOrderBackendClient(RealBackendApiClient.over(wc))),
            post("/api/v1/orders/" + id + "/handovers/report/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")),
        relay(
            "OrgUnitBankProxyController#downloadStatement",
            wc ->
                new OrgUnitBankProxyController(
                    new BankBackendClient(RealBackendApiClient.over(wc)),
                    new OrgUnitBankRequestsBackendClient(RealBackendApiClient.over(wc))),
            get("/api/proxy/org-units/bank/accounts/" + id + "/statement")
                .param("from", FROM)
                .param("to", TO)),
        relay(
            "PersonalBlueprintImportProxyController#preview",
            wc ->
                new PersonalBlueprintImportProxyController(
                    new BlueprintBackendClient(RealBackendApiClient.over(wc)),
                    mock(IngestHandoffService.class),
                    new BlueprintExportUploadGate(new StaticMessageSource())),
            multipart("/personal-inventory/blueprints/import/preview").file(upload())));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("relays")
  void aBackendConflictReachesAnAjaxCallerAs409NotAs500(
      String name,
      Function<WebClient, Object> controller,
      AbstractMockHttpServletRequestBuilder<?> request)
      throws Exception {
    backend.enqueue(
        new MockResponse()
            .setResponseCode(409)
            .setHeader("Content-Type", "application/problem+json")
            .setBody("{\"code\":\"CONFLICT\",\"status\":409}"));

    mockMvc(controller)
        .perform(request.header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.code").value("CONFLICT"));

    assertEquals(1, backend.getRequestCount(), name + " must have reached the backend once");
    assertTrue(
        adviceLog.list.stream().noneMatch(e -> e.getLevel() == Level.ERROR),
        name + ": a relayed 4xx must not be logged at ERROR (REQ-OBS-001)");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("relays")
  void anUnusableTokenStartsTheReauthenticationFlowNotA500(
      String name,
      Function<WebClient, Object> controller,
      AbstractMockHttpServletRequestBuilder<?> request)
      throws Exception {
    WebClient failing =
        WebClient.builder()
            .baseUrl(backend.url("/").toString())
            .filter((clientRequest, next) ->
                Mono.error(
                    new ClientAuthorizationException(new OAuth2Error("invalid_grant"), "keycloak")))
            .build();

    MockMvcBuilders.standaloneSetup(controller.apply(failing))
        .setControllerAdvice(
            new GlobalExceptionHandler(new StaticMessageSource(), new SessionGates(List.of())))
        .build()
        .perform(request.header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().exists("X-Reauthenticate"))
        .andExpect(jsonPath("$.code").value("REAUTH_REQUIRED"));

    assertEquals(0, backend.getRequestCount(), name + " must not reach the backend");
  }

  @Test
  void aBackend404OnADownloadNavigationRendersTheErrorPageWith404() throws Exception {
    backend.enqueue(new MockResponse().setResponseCode(404));

    mockMvc(wc ->
            new DataExportProxyController(
                new IdentityBackendClient(RealBackendApiClient.over(wc)), exportTimeouts()))
        .perform(get("/api/proxy/me/export/pdf"))
        .andExpect(status().isNotFound());
  }

  @Test
  void aBackend503StaysA503AndIsTheOneFaultLoggedAtError() throws Exception {
    backend.enqueue(new MockResponse().setResponseCode(503));

    mockMvc(wc ->
            new HangarDeleteAllProxyController(
                new HangarBackendClient(RealBackendApiClient.over(wc))))
        .perform(delete("/hangar/ships/all").header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

    assertTrue(
        adviceLog.list.stream().anyMatch(e -> e.getLevel() == Level.ERROR),
        "a backend 5xx is a server fault and is logged at ERROR");
  }

  @Test
  void aRefusedBlueprintImportReachesThePageWithTheBackendsLocalisedDetail() throws Exception {
    backend.enqueue(
        new MockResponse()
            .setResponseCode(400)
            .setHeader("Content-Type", "application/problem+json")
            .setBody(
                "{\"status\":400,\"code\":\"BAD_REQUEST\","
                    + "\"detail\":\"Die Datei hat eine Formatversion, die das Basetool nicht lesen"
                    + " kann; nur Version 1.x wird gelesen.\"}"));

    mockMvc(wc ->
            new PersonalBlueprintImportProxyController(
                new BlueprintBackendClient(RealBackendApiClient.over(wc)),
                mock(IngestHandoffService.class),
                new BlueprintExportUploadGate(new StaticMessageSource())))
        .perform(
            multipart("/personal-inventory/blueprints/import/preview")
                .file(upload())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(
            jsonPath("$.detail")
                .value(
                    "Die Datei hat eine Formatversion, die das Basetool nicht lesen kann;"
                        + " nur Version 1.x wird gelesen."));
  }

  @Test
  void anOversizedBlueprintExportIsRefusedWith413WithoutABackendCall() throws Exception {
    MockMultipartFile oversized =
        new MockMultipartFile(
            "file",
            "blueprints.json",
            "application/json",
            new byte[(int) BlueprintExportUploadGate.MAX_EXPORT_BYTES + 1]);

    mockMvc(wc ->
            new PersonalBlueprintImportProxyController(
                new BlueprintBackendClient(RealBackendApiClient.over(wc)),
                mock(IngestHandoffService.class),
                new BlueprintExportUploadGate(new StaticMessageSource())))
        .perform(
            multipart("/personal-inventory/blueprints/import/preview")
                .file(oversized)
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("UPLOAD_TOO_LARGE"));

    assertEquals(0, backend.getRequestCount(), "an oversized upload must not be relayed");
  }

  private MockMvc mockMvc(Function<WebClient, Object> controller) {
    return MockMvcBuilders.standaloneSetup(controller.apply(webClient))
        .setControllerAdvice(
            new GlobalExceptionHandler(new StaticMessageSource(), new SessionGates(List.of())))
        .build();
  }

  private static Arguments relay(
      String name,
      Function<WebClient, Object> controller,
      AbstractMockHttpServletRequestBuilder<?> request) {
    return Arguments.of(name, controller, request);
  }

  private static MockMultipartFile upload() {
    return new MockMultipartFile(
        "file", "upload.json", "application/json", "{}".getBytes(StandardCharsets.UTF_8));
  }

  private static AppHttpProperties exportTimeouts() {
    AppHttpProperties properties = mock(AppHttpProperties.class);
    when(properties.exportResponseTimeout()).thenReturn(Duration.ofSeconds(5));
    return properties;
  }
}
