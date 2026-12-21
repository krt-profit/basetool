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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/**
 * The first relayed exchange routes end to end through both gates, with the backend relay mocked
 * (REQ-XCH-001, REQ-XCH-011, REQ-XCH-026, REQ-CATX-028).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeControllerTest {

  private static final String TOKEN = "controller-token";

  /** The longest name the published {@code location} schema allows. */
  private static final int PUBLISHED_NAME = 200;

  /** The longest name the Basetool's catalogue stores for a location. */
  private static final int STORED_NAME = 255;

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeRelay relay;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;
  @Autowired private MeterRegistry meterRegistry;

  private MockMvc mockMvc;
  private ECKey key;
  private String member;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    member = UUID.randomUUID().toString();
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                "exchange.connect exchange.stock.read",
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(
            ExchangeTestSupport.registryWithLimits(
                Set.of("exchange.connect", "exchange.stock.read"), "2.0.0", 120));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
  }

  @Test
  void resolveRelaysAValidBodyAndReportsItsUnknownFields() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST), eq("/api/v1/exchange/catalog/resolve"), any(), any(), isNull()))
        .thenReturn(ok("{\"results\":[{\"index\":0,\"status\":\"unmatched\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/catalog/resolve",
            "{\"kind\":\"ITEM\",\"hint\":1,\"refs\":[{\"name\":\"x\",\"colour\":\"red\"}]}",
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results[0].status").value("unmatched"))
        .andExpect(jsonPath("$.warnings.length()").value(2))
        .andExpect(jsonPath("$.warnings[?(@.pointer == '/hint')].code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.warnings[?(@.pointer == '/refs/0/colour')]").exists());

    ArgumentCaptor<ExchangeRequestContext> admitted =
        ArgumentCaptor.forClass(ExchangeRequestContext.class);
    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/catalog/resolve"),
            any(),
            admitted.capture(),
            isNull());
    assertThat(admitted.getValue().member()).isEqualTo(member);
    assertThat(admitted.getValue().capabilities())
        .containsExactlyInAnyOrder("exchange.connect", "exchange.stock.read");
    assertThat(admitted.getValue().connectedAt())
        .isBetween(Instant.now().getEpochSecond() - 120L, Instant.now().getEpochSecond());
  }

  @Test
  void aResolveOfItemsCountsAgainstTheItemsDailyCap() throws Exception {
    when(catalogTransfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenReturn(ExchangeCatalogTransfers.Admission.COUNTED);
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"results\":[{\"index\":0,\"status\":\"unmatched\"}]}"));

    resolve("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"},{\"name\":\"y\"}]}")
        .andExpect(status().isOk());

    verify(catalogTransfers)
        .admitResolve(
            any(),
            eq(
                new ExchangeCatalogTransfers.Scope(
                    ExchangeTestSupport.CLIENT, member, "items", "member")),
            eq(1L),
            eq(10));
    verify(catalogTransfers, never()).refund(any());
  }

  @Test
  void aResolveOfBlueprintsCountsAgainstTheBlueprintsDomain() throws Exception {
    when(catalogTransfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenReturn(ExchangeCatalogTransfers.Admission.COUNTED);
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"results\":[{\"index\":0,\"status\":\"unmatched\"}]}"));

    resolve("{\"kind\":\"BLUEPRINT\",\"refs\":[{\"name\":\"x\"}]}").andExpect(status().isOk());

    verify(catalogTransfers)
        .admitResolve(
            any(),
            argThat(scope -> ExchangeRoutes.CATALOG_DOMAIN_BLUEPRINTS.equals(scope.domain())),
            eq(1L),
            anyInt());
  }

  @Test
  void aResolveOfItemsPastTheCapIsQuotaExceededBeforeTheRelay() throws Exception {
    when(catalogTransfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenReturn(ExchangeCatalogTransfers.Admission.EXHAUSTED);

    resolve("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"}]}")
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aResolveOfItemsThatCannotBeCountedFailsClosed() throws Exception {
    when(catalogTransfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenThrow(new ExchangeUnavailableException("down", null));

    resolve("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"}]}")
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "30"))
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aCountedResolveThatFailsGivesItsTransfersBack() throws Exception {
    when(catalogTransfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenReturn(ExchangeCatalogTransfers.Admission.COUNTED);
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ExchangeRelay.Result.failed());

    resolve("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"}]}").andExpect(status().isBadGateway());

    verify(catalogTransfers).refund(any());
  }

  @Test
  void anInvalidBodyIsRefusedBeforeTheRelay() throws Exception {
    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/catalog/resolve",
            "{\"kind\":\"SPACESHIP\",\"refs\":[]}",
            "VerseKit/2.1.0")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"))
        .andExpect(jsonPath("$.errors[?(@.pointer == '/kind')]").exists());

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void anAnswerThatBreaksTheContractIsARelayFailure() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(ok("{\"places\":[]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value("BACKEND_RELAY_FAILED"));
    verify(relay).countContractBroken(ExchangeTestSupport.CLIENT);
    verify(relay, never()).countPassedOn(anyString());
  }

  @Test
  void anAnswerWithAPropertyItsSchemaDoesNotDeclareFailsClosed() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(
            ok("{\"items\":[{\"name\":\"Area18\",\"description\":\"A city on ArcCorp.\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value("BACKEND_RELAY_FAILED"))
        .andExpect(jsonPath("$.items").doesNotExist());
    verify(relay).countContractBroken(ExchangeTestSupport.CLIENT);
  }

  @Test
  void locationsPassThroughWhenTheyMatch() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(ok("{\"items\":[{\"name\":\"Area18\",\"uex\":{\"kind\":\"CITY\",\"id\":3}}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").value("Area18"));
    verify(relay).countPassedOn(ExchangeTestSupport.CLIENT);
    verify(relay, never()).countContractBroken(anyString());
  }

  @Test
  void aLocationNameCutToTheContractsLengthPassesThrough() throws Exception {
    String name = "L".repeat(PUBLISHED_NAME);
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(ok("{\"items\":[{\"name\":\"" + name + "\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").value(name));
    verify(relay).countPassedOn(ExchangeTestSupport.CLIENT);
  }

  @Test
  void aLocationNameLongerThanTheContractAllowsFailsTheWholeList() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(
            ok(
                "{\"items\":[{\"name\":\"Area18\"},{\"name\":\""
                    + "L".repeat(STORED_NAME)
                    + "\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value("BACKEND_RELAY_FAILED"))
        .andExpect(jsonPath("$.items").doesNotExist());
    verify(relay).countContractBroken(ExchangeTestSupport.CLIENT);
  }

  @Test
  void aBackendRefusalWithARegistryCodePassesThrough() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(new ExchangeRelay.Result(403, null, "TERMS_NOT_ACCEPTED", "Accept the terms."));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("TERMS_NOT_ACCEPTED"));
  }

  @Test
  void aRelayedUnavailableGateCodeCarriesTheGatewayGatesRetryAfter() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(503, null, "EXCHANGE_DISABLED", "The exchange is off."));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.GET,
            "/exchange/v1/catalog/locations",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string("Retry-After", "30"))
        .andExpect(jsonPath("$.code").value("EXCHANGE_DISABLED"));
  }

  @Test
  void theServiceDocumentAnswersTheBackendGatesRefusalAsTheGatewayGateDoes() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/me/installation"), isNull(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(403, null, "CLIENT_SUSPENDED", "This client is suspended."));

    ExchangeTestSupport.call(
            mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, "VerseKit/2.1.0")
        .andExpect(status().isForbidden())
        .andExpect(header().doesNotExist("Retry-After"))
        .andExpect(jsonPath("$.code").value("CLIENT_SUSPENDED"))
        .andExpect(jsonPath("$.apiVersion").doesNotExist());
  }

  @Test
  void theServiceDocumentAnswersTheMembersRefusalInsteadOfLeavingOutTheInstallation()
      throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/me/installation"), isNull(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                403,
                null,
                "TERMS_NOT_ACCEPTED",
                "The member has not accepted the current terms of use; they accept them in the"
                    + " Basetool."));

    ExchangeTestSupport.call(
            mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, "VerseKit/2.1.0")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("TERMS_NOT_ACCEPTED"))
        .andExpect(jsonPath("$.apiVersion").doesNotExist())
        .andExpect(jsonPath("$.installationId").doesNotExist());
    verify(relay, never()).countPassedOn(anyString());
  }

  @Test
  void theServiceDocumentNamesTheGrantsLimitsAndInstallation() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/me/installation"), isNull(), any(), any()))
        .thenReturn(ok("{\"installationId\":\"inst-1\",\"firstSeenAt\":\"2026-09-27T10:00:00Z\"}"));

    ExchangeTestSupport.call(
            mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.apiVersion").value("1.0"))
        .andExpect(jsonPath("$.capabilities.length()").value(2))
        .andExpect(jsonPath("$.installationId").value("inst-1"))
        .andExpect(jsonPath("$.limits.batchMaxOps").value(500))
        .andExpect(jsonPath("$.limits.requestsPerMinute").value(120))
        .andExpect(jsonPath("$.minClientVersion").value("2.0.0"))
        .andExpect(jsonPath("$.docsUrl").exists());
    verify(relay).countPassedOn(ExchangeTestSupport.CLIENT);
  }

  @Test
  void theServiceDocumentStandsWithoutAnInstallation() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ExchangeRelay.Result.failed());

    ExchangeTestSupport.call(
            mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.installationId").doesNotExist());
    verify(relay, never()).countPassedOn(anyString());
  }

  @Test
  void aLabelThatBreaksTheRuleNeverReachesTheBackend() throws Exception {
    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/me/installation",
            "{\"label\":\" leading space\"}",
            "VerseKit/2.1.0")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theServiceDocumentOmitsLimitsTheClientDoesNotOverride() throws Exception {
    when(registryReader.current())
        .thenReturn(
            ExchangeTestSupport.registry(
                true, true, Set.of("exchange.connect", "exchange.stock.read"), null));
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"firstSeenAt\":\"2026-09-27T10:00:00Z\"}"));

    ExchangeTestSupport.call(mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.installationId").doesNotExist())
        .andExpect(jsonPath("$.limits.requestsPerMinute").doesNotExist())
        .andExpect(jsonPath("$.limits.catalogTransfersPerDay").doesNotExist())
        .andExpect(jsonPath("$.minClientVersion").isEmpty());
  }

  @Test
  void theServiceDocumentNamesTheCatalogueOverrides() throws Exception {
    when(registryReader.current())
        .thenReturn(
            ExchangeTestSupport.registryWithCatalogLimits(
                Set.of("exchange.connect", "exchange.stock.read"), 30, 300, 5));
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"firstSeenAt\":\"2026-09-27T10:00:00Z\"}"));

    ExchangeTestSupport.call(mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.limits.catalogMemberRequestsPerMinute").value(30))
        .andExpect(jsonPath("$.limits.catalogClientRequestsPerMinute").value(300))
        .andExpect(jsonPath("$.limits.catalogTransfersPerDay").value(5));
  }

  @Test
  void unknownFieldsJoinTheWarningsTheBackendAlreadySent() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(
            ok(
                "{\"results\":[{\"index\":0,\"status\":\"unmatched\"}],"
                    + "\"warnings\":[{\"pointer\":\"/refs/0/locKey\",\"code\":\"LOC_KEY_UNRESOLVED\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/catalog/resolve",
            "{\"kind\":\"ITEM\",\"extra\":true,\"refs\":[{\"locKey\":\"k\"}]}",
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.warnings.length()").value(2))
        .andExpect(jsonPath("$.warnings[1].pointer").value("/extra"));
  }

  @Test
  void aCleanBodyGetsNoWarnings() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"results\":[{\"index\":0,\"status\":\"unmatched\"}]}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/catalog/resolve",
            "{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"x\"}]}",
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.warnings").doesNotExist());
  }

  /**
   * Posts a resolve as the member.
   *
   * @param body the resolve request
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions resolve(String body) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.POST,
        "/exchange/v1/catalog/resolve",
        body,
        "VerseKit/2.1.0");
  }

  @Test
  void aLabelIsRelayedAndItsUnknownFieldsIgnored() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST), eq("/api/v1/exchange/me/installation"), any(), any(), any()))
        .thenReturn(ok("{\"installationId\":\"inst-1\",\"label\":\"Gaming PC\"}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/me/installation",
            "{\"label\":\"Gaming PC\",\"hostname\":\"never-sent\"}",
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.label").value("Gaming PC"))
        .andExpect(jsonPath("$.warnings").doesNotExist());
  }

  @Test
  void theAccountCheckIsRelayedAndAnswersOnlyTheResult() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST), eq("/api/v1/exchange/me/account-check"), any(), any(), any()))
        .thenReturn(ok("{\"result\":\"mismatch\"}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/me/account-check",
            "{\"handle\":\"Alt_Account\"}",
            "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(content().json("{\"result\":\"mismatch\"}", JsonCompareMode.STRICT));

    ArgumentCaptor<JsonNode> relayed = ArgumentCaptor.forClass(JsonNode.class);
    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/account-check"),
            relayed.capture(),
            any(),
            any());
    assertThat(relayed.getValue().get("handle").asString()).isEqualTo("Alt_Account");
  }

  @Test
  void aValueThatIsNoHandleIsRefusedWithoutEchoOrLogAndNeverRelayed() throws Exception {
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    root.addAppender(appender);
    String body;
    try {
      body =
          ExchangeTestSupport.call(
                  mockMvc,
                  key,
                  TOKEN,
                  HttpMethod.POST,
                  "/exchange/v1/me/account-check",
                  "{\"handle\":\"guess who;\"}",
                  "VerseKit/2.1.0")
              .andExpect(status().isBadRequest())
              .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"))
              .andExpect(jsonPath("$.errors[0].pointer").value("/handle"))
              .andReturn()
              .getResponse()
              .getContentAsString();
    } finally {
      root.detachAppender(appender);
    }

    assertThat(body).doesNotContain("guess who");
    assertThat(appender.list).noneMatch(e -> e.getFormattedMessage().contains("guess who"));
    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void anAccountCheckAnswerOutsideTheContractIsARelayFailure() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"result\":\"maybe\"}"));

    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/me/account-check",
            "{\"handle\":\"Cutter_Pilot\"}",
            "VerseKit/2.1.0")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value("BACKEND_RELAY_FAILED"));
  }

  @Test
  void locationsWithoutTheStarmapScopeAreAdmittedAndCountedWhileTheTransitionRuns()
      throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(ok("{\"items\":[{\"name\":\"Area18\"}]}"));
    double before = transitionUses(CatalogScopeTransition.ROUTE_LOCATIONS);

    locations().andExpect(status().isOk());

    assertThat(transitionUses(CatalogScopeTransition.ROUTE_LOCATIONS)).isEqualTo(before + 1);
  }

  @Test
  void locationsWithTheStarmapScopeAreNotCountedAsATransitionUse() throws Exception {
    grant("exchange.connect", "exchange.catalog.starmap.read");
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/catalog/locations"), any(), any(), any()))
        .thenReturn(ok("{\"items\":[{\"name\":\"Area18\"}]}"));
    double before = transitionUses(CatalogScopeTransition.ROUTE_LOCATIONS);

    locations().andExpect(status().isOk());

    assertThat(transitionUses(CatalogScopeTransition.ROUTE_LOCATIONS)).isEqualTo(before);
  }

  @Test
  void aResolveWithoutItsKindsScopeIsAdmittedAndCountedWhileTheTransitionRuns() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok("{\"results\":[{\"index\":0,\"status\":\"unmatched\"}]}"));
    double before = transitionUses(CatalogScopeTransition.ROUTE_RESOLVE);

    resolve("{\"kind\":\"MATERIAL\",\"refs\":[{\"name\":\"x\"}]}").andExpect(status().isOk());

    assertThat(transitionUses(CatalogScopeTransition.ROUTE_RESOLVE)).isEqualTo(before + 1);
  }

  @Test
  void theServiceDocumentAnnouncesTheTransitionWithItsEndWhileItRuns() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ExchangeRelay.Result.failed());

    ExchangeTestSupport.call(
            mockMvc, key, TOKEN, HttpMethod.GET, "/exchange/v1", null, "VerseKit/2.1.0")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.deprecations.length()").value(1))
        .andExpect(
            jsonPath("$.deprecations[0].feature")
                .value(ExchangeController.SCOPE_TRANSITION_FEATURE))
        .andExpect(jsonPath("$.deprecations[0].sunset").value("2099-01-01T00:00:00Z"))
        .andExpect(
            jsonPath("$.deprecations[0].link")
                .value("https://krt-profit.github.io/basetool/resources/catalog#scopes"));
  }

  /**
   * Reads the member's locations.
   *
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions locations() throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.GET,
        "/exchange/v1/catalog/locations",
        null,
        "VerseKit/2.1.0");
  }

  /**
   * Lets the token and the registry grant exactly the given scopes.
   *
   * @param scopes the scopes
   * @throws Exception if the key's thumbprint cannot be computed
   */
  private void grant(String... scopes) throws Exception {
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                String.join(" ", scopes),
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(Set.of(scopes), "2.0.0", 120));
  }

  /**
   * Reads the scope transition's use counter of the test client on one route.
   *
   * @param route the {@code route} label
   * @return the count so far
   */
  private double transitionUses(String route) {
    return meterRegistry
        .find(MetricNames.EXCHANGE_SCOPE_TRANSITION_USES)
        .tag(MetricNames.TAG_CLIENT_ID, ExchangeTestSupport.CLIENT)
        .tag(MetricNames.TAG_ROUTE, route)
        .counters()
        .stream()
        .mapToDouble(Counter::count)
        .sum();
  }
}
