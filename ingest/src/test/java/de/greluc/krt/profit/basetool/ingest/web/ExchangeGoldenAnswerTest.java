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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffKind;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ServiceAccountTokenProvider;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import de.greluc.krt.profit.basetool.testsupport.exchange.ExchangeSeam;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.boot.web.servlet.ServletContextInitializerBeans;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Records the gateway's answer on every {@code /exchange/v1} route under a fixed backend stub and
 * compares it byte for byte with the committed golden answer (REQ-XCH-036): the client's request,
 * what the relay sent to the backend with every header, and the status, every header and the body
 * the client got back.
 *
 * <p>Only these volatile values are normalised, each to a named placeholder: the DPoP key's
 * thumbprint, the token's connection time, the correlation id, the DPoP nonce and the idempotency
 * key. Tracing is off in the test profile, so the relay carries no trace context (its propagation
 * is {@code MonitoringTracingPropagationTest}'s). The backend stub answers with the published
 * fixtures. The goldens are the baseline a re-package of the gateway must keep; on a difference the
 * observed answer is written under {@code build/exchange-golden/} for review.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeGoldenAnswerTest {

  private static final Path GOLDEN = Path.of("src/test/resources/exchange/golden");

  private static final Path OBSERVED = Path.of("build/exchange-golden");

  private static final String TOKEN = "golden-token";

  private static final String GATEWAY_TOKEN = "gateway-service-token";

  private static final String MEMBER = "6f1c2e7a-3b4d-4c5e-8f60-718293a4b5c6";

  private static final String USER_AGENT = "VerseKit/2.1.0";

  /** Every scope a route reads, which is what the golden client holds. */
  private static final Set<String> SCOPES = ExchangeSeam.CAPABILITY_SCOPES;

  /** Relayed request headers left out of a golden, each with the reason. */
  private static final Map<String, String> UNRECORDED_RELAY_HEADERS =
      Map.of(
          "host", "the stub's random port",
          "user-agent", "the JDK's HTTP client version",
          "connection", "transport detail of the JDK's HTTP client",
          "upgrade", "transport detail of the JDK's HTTP client",
          "http2-settings", "transport detail of the JDK's HTTP client");

  private static final String PREVIEW =
      "{\"total\":1,\"matched\":1,\"matchedByAlias\":0,\"suggested\":0,\"unmatched\":0,"
          + "\"alreadyOwned\":0,\"entries\":[]}";

  private static final String REFINERY_DRAFT =
      "{\"ownerId\":\"" + MEMBER + "\",\"goods\":[],\"issues\":[]}";

  private static final String SHIP_PAGE =
      "{\"items\":[{\"shipId\":\"0b9f6c1e-2a3d-4e5f-8a7b-9c0d1e2f3a4b\",\"version\":0,"
          + "\"shipType\":{\"bt\":\"7c8d9e0f-1a2b-4c3d-8e4f-5a6b7c8d9e0f\",\"name\":\"Cutlass"
          + " Black\"},\"insurance\":{\"kind\":\"LTI\"},\"origin\":\"PLEDGE\",\"fitted\":false,\"orgUnit\":{\"id\":\"0d6f3c1a-5b2e-4f7a-9c8d-1e2f3a4b5c6d\",\"name\":\"Staffel"
          + " Nord\",\"shorthand\":\"NORD\",\"kind\":\"SQUADRON\"},\"orgUnitVersion\":1}],"
          + "\"removed\":[],\"nextCursor\":\"f1.9.0\",\"hasMore\":false}";

  private static MockWebServer backend;

  private static final Map<String, MockResponse> OVERRIDES = new ConcurrentHashMap<>();

  private static final List<RecordedRequest> RELAYED = new ArrayList<>();

  private static final Set<String> RELAYED_OPERATIONS = new TreeSet<>();

  /** A path segment holding an id, which the seam writes as {@code {id}}. */
  private static final Pattern ID_SEGMENT =
      Pattern.compile("/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?=/|$)");

  /** A catalogue snapshot page's version and page segments, which the seam writes as templates. */
  private static final Pattern SNAPSHOT_PAGE = Pattern.compile("/v/[0-9]+/[0-9]+$");

  /** The seam's template of a catalogue snapshot page's version and page segments. */
  private static final String SNAPSHOT_PAGE_TEMPLATE = "/v/{version}/{page}";

  /** The manufacturers catalogue entry the backend stub answers, at version 7. */
  private static final String CATALOG_ENTRY =
      "catalog-entry--member/valid/manufacturers-member.json";

  @Autowired private WebApplicationContext context;
  @Autowired private MeterRegistry meterRegistry;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService stagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeQuotas quotas;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ServiceAccountTokenProvider tokenProvider;

  private MockMvc mockMvc;
  private ECKey key;
  private String thumbprint;
  private Instant issuedAt;

  @BeforeAll
  static void startBackend() throws IOException {
    backend = new MockWebServer();
    backend.setDispatcher(
        new Dispatcher() {
          @Override
          public @NotNull MockResponse dispatch(@NotNull RecordedRequest request) {
            String target = request.getMethod() + " " + pathOf(request);
            synchronized (RELAYED) {
              RELAYED.add(request);
              RELAYED_OPERATIONS.add(target);
            }
            MockResponse override = OVERRIDES.get(target);
            return override != null
                ? override
                : json(200, defaultAnswer(target, readsFeed(request)));
          }
        });
    backend.start();
  }

  @AfterAll
  static void stopBackend() throws IOException {
    backend.shutdown();
  }

  /**
   * Points the relay at the backend stub.
   *
   * @param registry the dynamic property registry of the test context
   */
  @DynamicPropertySource
  static void backendUrl(DynamicPropertyRegistry registry) {
    registry.add("app.ingest.backend-base-url", () -> backend.url("/").toString());
  }

  @BeforeEach
  void setUp() throws Exception {
    OVERRIDES.clear();
    synchronized (RELAYED) {
      RELAYED.clear();
      RELAYED_OPERATIONS.clear();
    }
    List<Filter> servletFilters = new ArrayList<>();
    for (ServletContextInitializer initializer : new ServletContextInitializerBeans(context)) {
      if (initializer instanceof FilterRegistrationBean<?> registration) {
        servletFilters.add(registration.getFilter());
      }
    }
    assertThat(servletFilters).as("the gateway's servlet filters").hasSizeGreaterThanOrEqualTo(5);
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(servletFilters.toArray(Filter[]::new))
            .apply(springSecurity())
            .build();
    key = ExchangeTestSupport.newKey();
    thumbprint = ExchangeTestSupport.thumbprint(key);
    issuedAt = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.SECONDS);
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                thumbprint,
                MEMBER,
                String.join(" ", new TreeSet<>(SCOPES)),
                issuedAt));
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithEveryArea(SCOPES, "2.0.0", 1000));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
    when(tokenProvider.currentToken()).thenReturn(GATEWAY_TOKEN);
    when(quotas.countWrite(anyString(), anyString()))
        .thenReturn(new ExchangeQuotas.Counted("ingest:xch:quota:golden", 1L));
    when(idempotency.claim(anyString())).thenReturn(Optional.of("claim-token"));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any())).thenReturn(true);
    when(budget.settle(
            anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any()))
        .thenReturn(true);
    when(stagingService.stagedBytes(any(), anyString())).thenReturn(222L);
    when(stagingService.stageDraft(
            eq(ExchangeTestSupport.CLIENT), eq(MEMBER), any(), anyString(), anyInt()))
        .thenAnswer(invocation ->
            new HandoffStagingService.Staged(
                "hid-" + invocation.getArgument(2, HandoffKind.class).name().toLowerCase(),
                "ingest:handoff:golden",
                222L));
    when(stagingService.stageMassChange(
            eq(ExchangeTestSupport.CLIENT), eq(MEMBER), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-mass", "ingest:handoff:golden", 321L));
  }

  @Test
  void everyRouteAnswersAsRecordedAndRelaysExactlyTheSeamsOperations() throws Exception {
    List<String> mismatched = new ArrayList<>();
    for (Map.Entry<String, Call> entry : routes().entrySet()) {
      if (!matches(entry.getKey(), record(entry.getValue()))) {
        mismatched.add(entry.getKey());
      }
    }
    assertThat(mismatched).as("goldens that differ; see " + OBSERVED).isEmpty();
    assertRelayedOperations(ExchangeSeam.relayOperations());
  }

  @Test
  void aRelayOperationTheSeamDoesNotKnowIsCaught() throws Exception {
    for (Call call : routes().values()) {
      record(call);
    }
    Set<String> extra = new TreeSet<>(ExchangeSeam.relayOperations());
    extra.add("GET " + ExchangeSeam.RELAY_PREFIX + "/me/stock/history");
    assertThatThrownBy(() -> assertRelayedOperations(extra)).isInstanceOf(AssertionError.class);
  }

  @Test
  void aRelayedRefusalAndARelayFailureAnswerAsRecorded() throws Exception {
    double brokenBefore = relayOutcomes("answer_contract_broken");
    List<String> mismatched = new ArrayList<>();
    OVERRIDES.put(
        "POST /api/v1/exchange/me/stock/changes", json(409, "{\"code\":\"OPTIMISTIC_LOCK\"}"));
    OVERRIDES.put("GET /api/v1/exchange/me/ships", json(403, "{\"code\":\"SCOPE_MISSING\"}"));
    OVERRIDES.put(
        "POST /api/v1/exchange/me/refinery-orders/changes",
        json(409, "{\"code\":\"PESSIMISTIC_LOCK\"}"));
    OVERRIDES.put("GET /api/v1/exchange/me/org-demand", json(500, "{\"code\":\"INTERNAL\"}"));
    OVERRIDES.put("GET /api/v1/exchange/catalog/locations", json(200, "{\"items\":[{}]}"));
    OVERRIDES.put(
        "GET /api/v1/exchange/me/installation", json(503, "{\"code\":\"EXCHANGE_DISABLED\"}"));
    Map<String, Call> refusals = new LinkedHashMap<>();
    refusals.put("refused-stock-changes-version-conflict", post("/me/stock/changes", stockSet()));
    refusals.put("refused-ships-scope-missing", get("/me/ships"));
    refusals.put(
        "refused-refinery-order-changes-pessimistic-lock",
        post(
            "/me/refinery-orders/changes",
            fixture(
                "change-set--refineryOrderChangeSet/valid/create-then-update-by-client-key.json")));
    refusals.put("failed-org-demand-backend-error", get("/me/org-demand"));
    refusals.put("failed-locations-answer-breaks-schema", get("/catalog/locations"));
    refusals.put("refused-service-document-exchange-disabled", get(""));
    refusals.put(
        "refused-refinery-draft-no-orders",
        post("/me/drafts/refinery-orders", fixture("refinery-draft/invalid/no-orders.json")));
    for (Map.Entry<String, Call> entry : refusals.entrySet()) {
      if (!matches(entry.getKey(), record(entry.getValue()))) {
        mismatched.add(entry.getKey());
      }
    }
    assertThat(mismatched).as("goldens that differ; see " + OBSERVED).isEmpty();
    assertThat(relayOutcomes("answer_contract_broken"))
        .as("the locations answer that breaks its schema")
        .isEqualTo(brokenBefore + 1);
  }

  @Test
  void anAnswerWithAnUndeclaredPropertyFailsClosedAndIsCountedAsABrokenContract() throws Exception {
    double before = relayOutcomes("answer_contract_broken");
    double passedBefore = relayOutcomes("ok");
    OVERRIDES.put(
        "GET /api/v1/exchange/me/ships",
        json(200, SHIP_PAGE.replace("\"fitted\":false", "\"fitted\":false,\"description\":\"x\"")));

    assertThat(matches("failed-ships-answer-carries-undeclared-property", record(get("/me/ships"))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
    assertThat(relayOutcomes("answer_contract_broken")).isEqualTo(before + 1);
    assertThat(relayOutcomes("ok")).isEqualTo(passedBefore);
  }

  @Test
  void theKrtAccountsHolderTransferFeeLegRelaysAsRecorded() throws Exception {
    OVERRIDES.put(
        "GET /api/v1/exchange/bank/accounts/{id}/bookings",
        json(200, fixture("page--bankBookingPage/valid/holder-transfer-fee.json")));

    assertThat(
            matches(
                "route-get-bank-bookings-holder-transfer-fee",
                record(get("/bank/accounts/11111111-2222-4333-8444-555555555500/bookings"))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
  }

  @Test
  void aDeclaredFreeFormMapPassesVerbatim() throws Exception {
    double passedBefore = relayOutcomes("ok");
    OVERRIDES.put(
        "GET /api/v1/exchange/me/ships",
        json(
            200,
            SHIP_PAGE.replace(
                "\"fitted\":false",
                "\"fitted\":false,\"extensions\":{\"org.example.fleet\":{\"colour\":\"red\","
                    + "\"slots\":[1,2]}}")));

    assertThat(matches("route-get-ships-with-extensions", record(get("/me/ships"))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
    assertThat(relayOutcomes("ok")).isEqualTo(passedBefore + 1);
  }

  @Test
  void aRefusedShareIsRelayedAsRecorded() throws Exception {
    OVERRIDES.put(
        "POST /api/v1/exchange/me/stock/changes",
        json(200, fixture("change-result/valid/share-refused.json")));

    assertThat(
            matches(
                "refused-stock-changes-share-not-a-member",
                record(
                    post(
                        "/me/stock/changes",
                        fixture("change-set--stockChangeSet/valid/share.json")))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
  }

  @Test
  void aRefusedUnshareIsRelayedAsRecorded() throws Exception {
    OVERRIDES.put(
        "POST /api/v1/exchange/me/stock/changes",
        json(200, fixture("change-result/valid/unshare-refused.json")));

    assertThat(
            matches(
                "refused-stock-changes-unshare-earmarked",
                record(
                    post(
                        "/me/stock/changes",
                        fixture("change-set--stockChangeSet/valid/unshare.json")))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
  }

  @Test
  void aBookInOfARetiredItemIsRelayedAsRecorded() throws Exception {
    OVERRIDES.put(
        "POST /api/v1/exchange/org-stock/changes",
        json(200, fixture("change-result/valid/item-retired.json")));

    assertThat(
            matches(
                "refused-org-stock-changes-item-retired",
                record(
                    post(
                        "/org-stock/changes",
                        fixture("change-set--orgStockChangeSet/valid/book-in.json")))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();
  }

  @Test
  void aHeldBackMassChangeIsStagedWithTheSeamsMembersAndAnswersAsRecorded() throws Exception {
    OVERRIDES.put(
        "POST /api/v1/exchange/me/stock/changes",
        json(409, "{\"code\":\"MASS_CHANGE_CONFIRMATION_REQUIRED\"}"));

    assertThat(
            matches(
                "staged-stock-changes-mass-change", record(post("/me/stock/changes", stockSet()))))
        .as("golden differs; see " + OBSERVED)
        .isTrue();

    ArgumentCaptor<String> staged = ArgumentCaptor.forClass(String.class);
    verify(stagingService)
        .stageMassChange(eq(ExchangeTestSupport.CLIENT), eq(MEMBER), staged.capture(), anyLong());
    assertThat(
            new TreeSet<>(JsonMapper.builder().build().readTree(staged.getValue()).propertyNames()))
        .isEqualTo(new TreeSet<>(ExchangeSeam.MASS_CHANGE_FIELDS));
  }

  @Test
  void theCatalogueSnapshotsConditionalReadAndRefusalsAnswerAsRecorded() throws Exception {
    List<String> mismatched = new ArrayList<>();
    if (!matches(
        "route-get-catalog-manufacturers-not-modified",
        record(getIfNoneMatch("/catalog/manufacturers", "\"7\"")))) {
      mismatched.add("route-get-catalog-manufacturers-not-modified");
    }
    OVERRIDES.put(
        "GET /api/v1/exchange/catalog/domains/manufacturers/v/{version}/{page}",
        json(410, "{\"code\":\"CATALOG_VERSION_EXPIRED\"}"));
    OVERRIDES.put(
        "GET /api/v1/exchange/catalog/domains/manufacturers",
        json(403, "{\"code\":\"SCOPE_MISSING\"}"));
    Map<String, Call> refusals = new LinkedHashMap<>();
    refusals.put(
        "refused-catalog-manufacturers-page-version-expired", get("/catalog/manufacturers/v/3/1"));
    refusals.put("refused-catalog-manufacturers-scope-missing", get("/catalog/manufacturers"));
    for (Map.Entry<String, Call> entry : refusals.entrySet()) {
      if (!matches(entry.getKey(), record(entry.getValue()))) {
        mismatched.add(entry.getKey());
      }
    }
    assertThat(mismatched).as("goldens that differ; see " + OBSERVED).isEmpty();
  }

  @Test
  void aChangedAnswerIsCaught() throws Exception {
    String observed = record(get("/me/stock"));
    String golden = golden("route-get-stock");
    assertThat(observed).isEqualTo(golden);
    String changed = observed.replace("\"quality\":1", "\"quality\":2");
    assertThat(changed).isNotEqualTo(observed);
    assertThatThrownBy(() -> assertThat(changed).isEqualTo(golden))
        .isInstanceOf(AssertionError.class);
  }

  /**
   * The calls of the default answers, one per route.
   *
   * @return the golden's name to the call
   * @throws IOException if a fixture cannot be read
   */
  private static @NotNull Map<String, Call> routes() throws IOException {
    Map<String, Call> routes = new LinkedHashMap<>();
    routes.put("route-get-service-document", get(""));
    routes.put(
        "route-post-installation",
        post("/me/installation", fixture("installation/valid/windows.json")));
    routes.put(
        "route-post-account-check",
        post("/me/account-check", fixture("account-check-request/valid/handle.json")));
    routes.put(
        "route-post-catalog-resolve",
        post(
            "/catalog/resolve",
            "{\"kind\":\"BLUEPRINT\",\"hint\":1,\"refs\":[{\"name\":\"Arrowhead\",\"colour\":\"red\"}]}"));
    routes.put("route-get-catalog-locations", get("/catalog/locations"));
    routes.put("route-get-catalog-manufacturers", get("/catalog/manufacturers"));
    routes.put("route-get-catalog-manufacturers-page", get("/catalog/manufacturers/v/7/1"));
    routes.put("route-get-catalog-items", get("/catalog/items"));
    routes.put("route-get-catalog-items-page", get("/catalog/items/v/7/1"));
    routes.put("route-get-catalog-blueprints", get("/catalog/blueprints"));
    routes.put("route-get-catalog-blueprints-page", get("/catalog/blueprints/v/7/1"));
    routes.put("route-get-catalog-commodities", get("/catalog/commodities"));
    routes.put("route-get-catalog-commodities-page", get("/catalog/commodities/v/7/1"));
    routes.put("route-get-catalog-blueprint-pools", get("/catalog/blueprint-pools"));
    routes.put("route-get-catalog-blueprint-pools-page", get("/catalog/blueprint-pools/v/7/1"));
    routes.put("route-get-catalog-contracts", get("/catalog/contracts"));
    routes.put("route-get-catalog-contracts-page", get("/catalog/contracts/v/7/1"));
    routes.put("route-get-catalog-contract-scenarios", get("/catalog/contract-scenarios"));
    routes.put(
        "route-get-catalog-contract-scenarios-page", get("/catalog/contract-scenarios/v/7/1"));
    routes.put("route-get-catalog-factions", get("/catalog/factions"));
    routes.put("route-get-catalog-factions-page", get("/catalog/factions/v/7/1"));
    routes.put("route-get-catalog-ships", get("/catalog/ships"));
    routes.put("route-get-catalog-ships-page", get("/catalog/ships/v/7/1"));
    routes.put("route-get-catalog-loadouts", get("/catalog/loadouts"));
    routes.put("route-get-catalog-loadouts-page", get("/catalog/loadouts/v/7/1"));
    routes.put("route-get-catalog-starmap", get("/catalog/starmap"));
    routes.put("route-get-catalog-starmap-page", get("/catalog/starmap/v/7/1"));
    routes.put("route-get-catalog-shops", get("/catalog/shops"));
    routes.put("route-get-catalog-shops-page", get("/catalog/shops/v/7/1"));
    routes.put("route-get-loaner-matrix", get("/loaner-matrix"));
    routes.put("route-get-blueprints", get("/me/blueprints?cursor=c-17&limit=50"));
    routes.put(
        "route-post-blueprint-changes",
        post(
            "/me/blueprints/changes",
            fixture("change-set--blueprintChangeSet/valid/add-and-remove.json")));
    routes.put("route-get-stock", get("/me/stock"));
    routes.put("route-post-stock-changes", post("/me/stock/changes", stockSet()));
    routes.put(
        "route-post-stock-changes-share",
        post("/me/stock/changes", fixture("change-set--stockChangeSet/valid/share.json")));
    routes.put(
        "route-post-stock-changes-unshare",
        post("/me/stock/changes", fixture("change-set--stockChangeSet/valid/unshare.json")));
    routes.put("route-get-ships", get("/me/ships?limit=10"));
    routes.put(
        "route-post-ship-changes",
        post(
            "/me/ships/changes", fixture("change-set--shipChangeSet/valid/link-then-upsert.json")));
    routes.put("route-get-loaners", get("/me/loaners?limit=10"));
    routes.put("route-get-loadouts", get("/me/loadouts?limit=10"));
    routes.put(
        "route-get-loadout-resolved",
        get("/me/loadouts/9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01/resolved"));
    routes.put(
        "route-post-loaner-changes",
        post(
            "/me/loaners/changes",
            fixture("change-set--loanerChangeSet/valid/update-hide-show.json")));
    routes.put(
        "route-get-loadout-notes", get("/me/loadouts/9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01/notes"));
    routes.put(
        "route-post-loadout-note-changes",
        post(
            "/me/loadouts/9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01/notes/changes",
            fixture("change-set--loadoutNoteChangeSet/valid/add-change-delete.json")));
    routes.put(
        "route-post-loadout-share",
        post("/me/loadouts/9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01/share", "{}"));
    routes.put(
        "route-post-loadout-share-end",
        post("/me/loadouts/9b1d6a52-0c3e-4f7a-8d21-5e6f7a8b9c01/share/end", "{}"));
    routes.put(
        "route-post-loadout-take-over",
        post("/me/loadouts/take-over", fixture("loadout-share--takeOver/valid/onto-a-ship.json")));
    routes.put(
        "route-post-share-code-open",
        post("/share-codes/open", fixture("loadout-share--code/valid/as-typed.json")));
    routes.put(
        "route-post-loadout-changes",
        post(
            "/me/loadouts/changes",
            fixture("change-set--loadoutChangeSet/valid/change-one-slot.json")));
    routes.put("route-get-refinery-orders", get("/me/refinery-orders?limit=10"));
    routes.put(
        "route-post-refinery-order-changes",
        post(
            "/me/refinery-orders/changes",
            fixture(
                "change-set--refineryOrderChangeSet/valid/create-then-update-by-client-key.json")));
    routes.put("route-get-org-demand", get("/me/org-demand"));
    routes.put("route-get-org-units", get("/me/org-units"));
    routes.put("route-get-patch-change", get("/me/patch-change"));
    routes.put(
        "route-post-patch-change-home-location",
        post(
            "/me/patch-change/home-location",
            fixture("patch-change--homeLocationChoice/valid/choice.json")));
    routes.put("route-get-org-stock", get("/org-stock"));
    routes.put(
        "route-post-org-stock-changes",
        post("/org-stock/changes", fixture("change-set--orgStockChangeSet/valid/book-out.json")));
    routes.put("route-get-store-choice-receivers", get("/me/store-choices/receivers"));
    routes.put(
        "route-get-store-choice-job-orders",
        get("/me/store-choices/job-orders?material=7c8d9e0f-1a2b-4c3d-8e4f-5a6b7c8d9e0f"));
    routes.put(
        "route-get-org-stock-members",
        get("/org-stock/members?unit=0c2f8a51-7d3e-4b9a-9f10-5a6b7c8d9e01"));
    routes.put(
        "route-get-org-stock-targets",
        get(
            "/org-stock/targets?unit=0c2f8a51-7d3e-4b9a-9f10-5a6b7c8d9e01"
                + "&material=c3b1e0c2-8a4e-4f64-9a51-2b9f5c7e0a11"));
    routes.put(
        "route-post-blueprint-draft",
        post("/me/drafts/blueprints", fixture("blueprint-draft/valid/corpus-slice.json")));
    routes.put(
        "route-post-refinery-draft",
        post("/me/drafts/refinery-orders", fixture("refinery-draft/valid/one-order.json")));
    routes.put("route-get-bank-accounts", get("/bank/accounts?limit=2"));
    routes.put(
        "route-get-bank-bookings",
        get(
            "/bank/accounts/5d0e9c1a-2b3f-4a6d-8e71-9c0b1a2d3e4f/bookings"
                + "?from=2026-11-01T00:00:00-01:00&limit=2"));
    routes.put(
        "route-get-bank-balance-series",
        get(
            "/bank/accounts/5d0e9c1a-2b3f-4a6d-8e71-9c0b1a2d3e4f/balance-series"
                + "?from=2026-11-06T00:00:00Z&to=2026-11-08T23:59:59Z"));
    routes.put("route-get-bank-queue", get("/bank/queue?limit=2"));
    routes.put("route-get-bank-requests", get("/bank/requests?limit=2"));
    routes.put(
        "route-post-bank-request",
        post("/bank/requests", fixture("bank-request-write--raise/valid/withdrawal.json")));
    routes.put(
        "route-post-bank-request-correction",
        new Call(
            HttpMethod.POST,
            "/bank/requests/33333333-4444-4555-8666-777777777777/correction",
            fixture("bank-request-write--correction/valid/new-amount.json"),
            Map.of()));
    routes.put(
        "route-post-bank-request-cancel",
        post(
            "/bank/requests/33333333-4444-4555-8666-777777777777/cancel",
            fixture("bank-request-write--cancel/valid/cancel.json")));
    routes.put("route-get-job-orders", get("/job-orders?limit=2"));
    routes.put("route-get-job-orders-feed", get("/job-orders?cursor=f1.1029384.0&limit=50"));
    routes.put("route-get-job-order-create-options", get("/job-orders/create-options"));
    routes.put(
        "route-post-job-order",
        post("/job-orders", fixture("job-order-write--create/valid/with-comment.json")));
    routes.put(
        "route-post-job-order-cancel",
        post(
            "/job-orders/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/cancel",
            fixture("job-order-write--cancel/valid/cancel.json")));
    routes.put(
        "route-post-job-order-target",
        post(
            "/job-orders/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/target",
            fixture("job-order-write--targetChange/valid/raise.json")));
    routes.put(
        "route-post-job-order-comment",
        post(
            "/job-orders/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/comment",
            fixture("job-order-write--comment/valid/comment.json")));
    routes.put("route-get-trade-route-catalog", get("/trade-routes/catalog"));
    routes.put("route-get-trade-route-settings", get("/trade-routes/settings"));
    routes.put(
        "route-post-trade-route-search",
        post("/trade-routes/jobs/search", fixture("trade-route-request/valid/every-field.json")));
    routes.put(
        "route-get-trade-route-job",
        get("/trade-routes/jobs/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"));
    routes.put(
        "route-post-trade-route-stop",
        post(
            "/trade-routes/jobs/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/stop",
            fixture("trade-route-request/valid/ship-list-only.json")));
    routes.put("route-get-trade-flight", get("/trade-routes/flight"));
    routes.put("route-get-trade-flight-history", get("/trade-routes/flight/history"));
    routes.put(
        "route-post-trade-flight-start",
        post(
            "/trade-routes/flight",
            fixture("trade-route-flight-write--start/valid/best-route.json")));
    routes.put(
        "route-post-trade-flight-position",
        post(
            "/trade-routes/flight/position",
            fixture("trade-route-flight-write--position/valid/next-leg.json")));
    routes.put(
        "route-post-trade-flight-tick",
        post(
            "/trade-routes/flight/loading-jobs/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
            fixture("trade-route-flight-write--tick/valid/as-planned.json")));
    routes.put(
        "route-post-trade-flight-marks",
        post(
            "/trade-routes/flight/marks",
            fixture("trade-route-flight-write--marks/valid/sold-out.json")));
    routes.put(
        "route-post-trade-flight-undo",
        post(
            "/trade-routes/flight/undo",
            fixture("trade-route-flight-write--counter/valid/counter.json")));
    routes.put(
        "route-post-trade-flight-redo",
        post(
            "/trade-routes/flight/redo",
            fixture("trade-route-flight-write--counter/valid/counter.json")));
    routes.put(
        "route-post-trade-flight-finish",
        post(
            "/trade-routes/flight/finish",
            fixture("trade-route-flight-write--counter/valid/counter.json")));
    routes.put(
        "route-post-trade-flight-abandon",
        post(
            "/trade-routes/flight/abandon",
            fixture("trade-route-flight-write--counter/valid/counter.json")));
    routes.put(
        "route-post-trade-flight-history-delete",
        post(
            "/trade-routes/flight/history/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/delete",
            fixture("trade-route-flight-write--delete/valid/delete.json")));
    routes.put("route-get-saved-trade-routes", get("/trade-routes/saved-routes"));
    routes.put(
        "route-get-saved-trade-route",
        get("/trade-routes/saved-routes/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"));
    routes.put(
        "route-post-saved-trade-route",
        post(
            "/trade-routes/saved-routes",
            fixture("saved-trade-route-write--create/valid/iron-run.json")));
    routes.put(
        "route-post-saved-trade-route-label",
        post(
            "/trade-routes/saved-routes/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/label",
            fixture("saved-trade-route-write--label/valid/new-name.json")));
    routes.put(
        "route-post-saved-trade-route-content",
        post(
            "/trade-routes/saved-routes/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/content",
            fixture("saved-trade-route-write--content/valid/next-result.json")));
    routes.put(
        "route-post-saved-trade-route-delete",
        post(
            "/trade-routes/saved-routes/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/delete",
            fixture("saved-trade-route-write--delete/valid/delete.json")));
    routes.put(
        "route-post-trade-route-open-saved",
        post(
            "/trade-routes/jobs/open-saved",
            fixture("trade-route-open--saved/valid/own-ships.json")));
    routes.put(
        "route-post-trade-route-open-shared",
        post(
            "/trade-routes/jobs/open-shared",
            fixture("trade-route-open--shared/valid/typed-code.json")));
    routes.put(
        "route-post-trade-route-replan",
        post(
            "/trade-routes/jobs/replan", fixture("trade-route-step--replan/valid/new-order.json")));
    routes.put(
        "route-post-trade-route-optimise",
        post(
            "/trade-routes/jobs/optimise",
            fixture("trade-route-step--optimise/valid/pinned.json")));
    routes.put(
        "route-post-trade-route-candidates",
        post(
            "/trade-routes/jobs/candidates",
            fixture("trade-route-step--candidates/valid/append.json")));
    routes.put(
        "route-post-trade-route-alternatives",
        post(
            "/trade-routes/jobs/alternatives",
            fixture("trade-route-step--alternatives/valid/first-stop.json")));
    routes.put("route-get-stop-ratings", get("/trade-routes/stop-ratings"));
    routes.put("route-get-own-stop-ratings", get("/trade-routes/stop-ratings/mine"));
    routes.put(
        "route-post-stop-rating",
        post(
            "/trade-routes/stop-ratings/reports",
            fixture("stop-rating-write--report/valid/stock.json")));
    routes.put(
        "route-post-stop-rating-delete",
        post(
            "/trade-routes/stop-ratings/reports/7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/delete",
            fixture("stop-rating-write--delete/valid/empty.json")));
    routes.put("route-get-openapi", get("/openapi.json"));
    routes.put("route-get-schema", get("/schemas/page.schema.json"));
    return routes;
  }

  /**
   * The backend stub's default answer per relay operation, the published fixture where one exists.
   *
   * @param target {@code METHOD path}
   * @param feed whether the request carries a feed cursor, for a route whose snapshot and feed
   *     answer differently
   * @return the answer's body
   */
  private static @NotNull String defaultAnswer(@NotNull String target, boolean feed) {
    try {
      return switch (target) {
        case "GET /api/v1/exchange/me/installation", "POST /api/v1/exchange/me/installation" ->
            fixture("installation/valid/response.json");
        case "POST /api/v1/exchange/me/account-check" ->
            fixture("account-check-response/valid/match.json");
        case "POST /api/v1/exchange/catalog/resolve" ->
            fixture("resolve-response/valid/mixed.json");
        case "GET /api/v1/exchange/catalog/locations" -> fixture("location-list/valid/two.json");
        case "GET /api/v1/exchange/catalog/domains/manufacturers" -> fixture(CATALOG_ENTRY);
        case "GET /api/v1/exchange/catalog/domains/manufacturers/v/{version}/{page}" ->
            fixture("catalog-page--manufacturersPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/items" ->
            fixture("catalog-entry--member/valid/items-member.json");
        case "GET /api/v1/exchange/catalog/domains/items/v/{version}/{page}" ->
            fixture("catalog-page--itemsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/blueprints" ->
            fixture("catalog-entry--member/valid/blueprints-member.json");
        case "GET /api/v1/exchange/catalog/domains/blueprints/v/{version}/{page}" ->
            fixture("catalog-page--blueprintsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/commodities" ->
            fixture("catalog-entry--member/valid/commodities-member.json");
        case "GET /api/v1/exchange/catalog/domains/commodities/v/{version}/{page}" ->
            fixture("catalog-page--commoditiesPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/blueprint-pools" ->
            fixture("catalog-entry--member/valid/blueprint-pools-member.json");
        case "GET /api/v1/exchange/catalog/domains/blueprint-pools/v/{version}/{page}" ->
            fixture("catalog-page--blueprintPoolsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/contracts" ->
            fixture("catalog-entry--member/valid/contracts-member.json");
        case "GET /api/v1/exchange/catalog/domains/contracts/v/{version}/{page}" ->
            fixture("catalog-page--contractsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/contract-scenarios" ->
            fixture("catalog-entry--member/valid/contract-scenarios-member.json");
        case "GET /api/v1/exchange/catalog/domains/contract-scenarios/v/{version}/{page}" ->
            fixture("catalog-page--contractScenariosPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/factions" ->
            fixture("catalog-entry--member/valid/factions-member.json");
        case "GET /api/v1/exchange/catalog/domains/factions/v/{version}/{page}" ->
            fixture("catalog-page--factionsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/ships" ->
            fixture("catalog-entry--member/valid/ships-member.json");
        case "GET /api/v1/exchange/catalog/domains/ships/v/{version}/{page}" ->
            fixture("catalog-page--shipsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/loadouts" ->
            fixture("catalog-entry--member/valid/loadouts-member.json");
        case "GET /api/v1/exchange/catalog/domains/loadouts/v/{version}/{page}" ->
            fixture("catalog-page--loadoutsPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/starmap" ->
            fixture("catalog-entry--member/valid/starmap-member.json");
        case "GET /api/v1/exchange/catalog/domains/starmap/v/{version}/{page}" ->
            fixture("catalog-page--starmapPage/valid/first-page.json");
        case "GET /api/v1/exchange/catalog/domains/shops" ->
            fixture("catalog-entry--member/valid/shops-member.json");
        case "GET /api/v1/exchange/catalog/domains/shops/v/{version}/{page}" ->
            fixture("catalog-page--shopsPage/valid/first-page.json");
        case "GET /api/v1/exchange/loaner-matrix" ->
            fixture("loaner-matrix/valid/granted-and-possible.json");
        case "GET /api/v1/exchange/me/blueprints" -> fixture("page--blueprintPage/valid/feed.json");
        case "GET /api/v1/exchange/me/stock" -> fixture("page--stockPage/valid/snapshot.json");
        case "GET /api/v1/exchange/me/ships" -> SHIP_PAGE;
        case "GET /api/v1/exchange/me/loaners" -> fixture("page--loanerPage/valid/feed.json");
        case "GET /api/v1/exchange/me/loadouts" -> fixture("page--loadoutPage/valid/feed.json");
        case "GET /api/v1/exchange/me/loadouts/{id}/resolved" ->
            fixture("resolved-loadout/valid/stand-in-and-empty-slot.json");
        case "POST /api/v1/exchange/me/loaners/changes" ->
            "{\"dryRun\":false,\"applied\":3,\"unchanged\":1,\"notApplied\":0,"
                + "\"results\":[{\"index\":3,\"result\":\"unchanged\"}],"
                + "\"detachedFromMissions\":1}";
        case "GET /api/v1/exchange/me/loadouts/{id}/notes" ->
            fixture("loadout-notes/valid/one-gone-slot.json");
        case "POST /api/v1/exchange/me/loadouts/{id}/notes/changes" ->
            "{\"dryRun\":false,\"applied\":3,\"unchanged\":0,\"notApplied\":0,\"results\":[]}";
        case "POST /api/v1/exchange/me/loadouts/{id}/share" ->
            fixture("loadout-share--share/valid/shared.json");
        case "POST /api/v1/exchange/me/loadouts/{id}/share/end" ->
            fixture("loadout-share--share/valid/ended.json");
        case "POST /api/v1/exchange/me/loadouts/take-over" ->
            fixture("loadout-share--takenOver/valid/numbered.json");
        case "POST /api/v1/exchange/share-codes/open" ->
            fixture("loadout-share--opened/valid/loadout.json");
        case "POST /api/v1/exchange/me/loadouts/changes" ->
            fixture("change-result/valid/loadout-slots-refused.json");
        case "GET /api/v1/exchange/me/refinery-orders" ->
            fixture("page--refineryOrderPage/valid/snapshot.json");
        case "POST /api/v1/exchange/me/refinery-orders/changes" ->
            fixture("change-result/valid/refinery-orders.json");
        case "GET /api/v1/exchange/me/org-demand" -> fixture("org-demand/valid/both-lists.json");
        case "GET /api/v1/exchange/me/org-units" -> fixture("org-unit-list/valid/all-kinds.json");
        case "GET /api/v1/exchange/me/patch-change" -> fixture("patch-change/valid/pending.json");
        case "POST /api/v1/exchange/me/patch-change/home-location" ->
            fixture("patch-change--homeLocationChosen/valid/chosen.json");
        case "GET /api/v1/exchange/org-stock" -> fixture("page--orgStockPage/valid/snapshot.json");
        case "GET /api/v1/exchange/org-stock/members" ->
            fixture("org-stock-members/valid/roster.json");
        case "GET /api/v1/exchange/org-stock/targets" ->
            fixture("org-stock-targets/valid/targets.json");
        case "GET /api/v1/exchange/me/store-choices/receivers" ->
            fixture("store-choice-receivers/valid/receivers.json");
        case "GET /api/v1/exchange/me/store-choices/job-orders" ->
            fixture("store-choice-job-orders/valid/job-orders.json");
        case "POST /api/v1/exchange/me/blueprints/changes",
            "POST /api/v1/exchange/me/stock/changes",
            "POST /api/v1/exchange/me/ships/changes",
            "POST /api/v1/exchange/org-stock/changes" ->
            "{\"dryRun\":false,\"applied\":1,\"unchanged\":0,\"notApplied\":1,"
                + "\"results\":[{\"index\":1,\"result\":\"unmatched\"}],"
                + "\"offersReduced\":0,\"offersRemoved\":0}";
        case "GET /api/v1/exchange/bank/accounts" ->
            fixture("page--bankAccountPage/valid/snapshot.json");
        case "GET /api/v1/exchange/bank/accounts/{id}/bookings" ->
            fixture("page--bankBookingPage/valid/first-page.json");
        case "GET /api/v1/exchange/bank/accounts/{id}/balance-series" ->
            fixture("bank-balance-series/valid/three-days.json");
        case "GET /api/v1/exchange/bank/queue" ->
            fixture("bank-queue/valid/staff-and-approver.json");
        case "GET /api/v1/exchange/bank/requests" ->
            fixture("page--bankRequestPage/valid/snapshot.json");
        case "POST /api/v1/exchange/bank/requests",
            "POST /api/v1/exchange/bank/requests/{id}/correction" ->
            fixture("bank-request-write--written/valid/pending.json");
        case "POST /api/v1/exchange/bank/requests/{id}/cancel" ->
            fixture("bank-request-write--cancelled/valid/cancelled.json");
        case "GET /api/v1/exchange/job-orders" ->
            fixture(
                feed
                    ? "page--jobOrderPage/valid/feed.json"
                    : "page--jobOrderPage/valid/snapshot.json");
        case "GET /api/v1/exchange/trade-routes/catalog" ->
            fixture("trade-route-catalog/valid/small.json");
        case "GET /api/v1/exchange/trade-routes/settings" ->
            fixture("trade-route-settings/valid/own-values.json");
        case "POST /api/v1/exchange/trade-routes/jobs/search" ->
            fixture("trade-route-job/valid/queued.json");
        case "GET /api/v1/exchange/trade-routes/jobs/{id}" ->
            fixture("trade-route-job/valid/completed.json");
        case "POST /api/v1/exchange/trade-routes/jobs/{id}/stop" ->
            fixture("trade-route-job/valid/completed.json");
        case "GET /api/v1/exchange/trade-routes/flight" ->
            fixture("trade-route-flight/valid/started.json");
        case "GET /api/v1/exchange/trade-routes/flight/history" ->
            fixture("trade-route-flight-history/valid/one-withheld.json");
        case "POST /api/v1/exchange/trade-routes/flight" ->
            fixture("trade-route-flight/valid/started.json");
        case "POST /api/v1/exchange/trade-routes/flight/position" ->
            fixture("trade-route-flight/valid/started.json");
        case "POST /api/v1/exchange/trade-routes/flight/loading-jobs/{id}" ->
            fixture("trade-route-flight/valid/ticked.json");
        case "POST /api/v1/exchange/trade-routes/flight/marks" ->
            fixture("trade-route-flight/valid/started.json");
        case "POST /api/v1/exchange/trade-routes/flight/undo" ->
            fixture("trade-route-flight/valid/started.json");
        case "POST /api/v1/exchange/trade-routes/flight/redo" ->
            fixture("trade-route-flight/valid/started.json");
        case "POST /api/v1/exchange/trade-routes/flight/finish" ->
            fixture("trade-route-flight-write--entry/valid/ended.json");
        case "POST /api/v1/exchange/trade-routes/flight/abandon" ->
            fixture("trade-route-flight-write--entry/valid/ended.json");
        case "POST /api/v1/exchange/trade-routes/flight/history/{id}/delete" ->
            fixture("trade-route-flight-write--entry/valid/ended.json");
        case "GET /api/v1/exchange/trade-routes/saved-routes" ->
            fixture("saved-trade-route-list/valid/one-withheld.json");
        case "GET /api/v1/exchange/trade-routes/saved-routes/{id}" ->
            fixture("saved-trade-route/valid/iron-run.json");
        case "POST /api/v1/exchange/trade-routes/saved-routes" ->
            fixture("saved-trade-route-write--written/valid/saved.json");
        case "POST /api/v1/exchange/trade-routes/saved-routes/{id}/label" ->
            fixture("saved-trade-route-write--written/valid/saved.json");
        case "POST /api/v1/exchange/trade-routes/saved-routes/{id}/content" ->
            fixture("saved-trade-route-write--written/valid/saved.json");
        case "POST /api/v1/exchange/trade-routes/saved-routes/{id}/delete" ->
            fixture("saved-trade-route-write--deleted/valid/deleted.json");
        case "POST /api/v1/exchange/trade-routes/jobs/open-saved" ->
            fixture("trade-route-job/valid/opened.json");
        case "POST /api/v1/exchange/trade-routes/jobs/open-shared" ->
            fixture("trade-route-job/valid/opened.json");
        case "POST /api/v1/exchange/trade-routes/jobs/replan" ->
            fixture("trade-route-job/valid/replanned.json");
        case "POST /api/v1/exchange/trade-routes/jobs/optimise" ->
            fixture("trade-route-job/valid/replanned.json");
        case "POST /api/v1/exchange/trade-routes/jobs/candidates" ->
            fixture("trade-route-job/valid/candidates.json");
        case "POST /api/v1/exchange/trade-routes/jobs/alternatives" ->
            fixture("trade-route-job/valid/alternatives.json");
        case "GET /api/v1/exchange/trade-routes/stop-ratings" ->
            fixture("stop-ratings/valid/rated.json");
        case "GET /api/v1/exchange/trade-routes/stop-ratings/mine" ->
            fixture("stop-rating-reports/valid/two.json");
        case "POST /api/v1/exchange/trade-routes/stop-ratings/reports" ->
            fixture("stop-rating-write--reported/valid/stock.json");
        case "POST /api/v1/exchange/trade-routes/stop-ratings/reports/{id}/delete" ->
            fixture("stop-rating-write--deleted/valid/deleted.json");
        case "GET /api/v1/exchange/job-orders/create-options" ->
            fixture("job-order-create-options/valid/logistician.json");
        case "POST /api/v1/exchange/job-orders" ->
            fixture("job-order-write--created/valid/open.json");
        case "POST /api/v1/exchange/job-orders/{id}/cancel" ->
            fixture("job-order-write--written/valid/cancelled.json");
        case "POST /api/v1/exchange/job-orders/{id}/target" ->
            fixture("job-order-write--targetChanged/valid/raised.json");
        case "POST /api/v1/exchange/job-orders/{id}/comment" ->
            fixture("job-order-write--written/valid/commented.json");
        case "POST /api/v1/exchange/me/drafts/blueprints" -> PREVIEW;
        case "POST /api/v1/exchange/me/drafts/refinery-orders" -> REFINERY_DRAFT;
        default -> "{\"code\":\"NOT_FOUND\"}";
      };
    } catch (IOException e) {
      throw new IllegalStateException("A published fixture is unreadable", e);
    }
  }

  /**
   * Sends one call through both gates and renders what the client sent, what the backend received
   * and what the client got back.
   *
   * @param call the call
   * @return the normalised rendering
   * @throws Exception if the request fails
   */
  private @NotNull String record(@NotNull Call call) throws Exception {
    synchronized (RELAYED) {
      RELAYED.clear();
    }
    String path = ExchangeSeam.GATEWAY_PREFIX + call.path();
    MockHttpServletResponse response =
        ExchangeTestSupport.call(
                mockMvc,
                key,
                TOKEN,
                call.method(),
                path,
                call.body(),
                USER_AGENT,
                ExchangeTestSupport.defaultIdempotencyKey(call.method()),
                request -> call.headers().forEach((name, value) -> request.header(name, value)))
            .andReturn()
            .getResponse();
    StringBuilder out = new StringBuilder();
    out.append("=== request\n").append(call.method().name()).append(' ').append(path).append('\n');
    new TreeMap<>(call.headers())
        .forEach((name, value) ->
            out.append(name.toLowerCase(Locale.ROOT)).append(": ").append(value).append('\n'));
    if (call.body() != null) {
      out.append(call.body().strip()).append('\n');
    }
    List<RecordedRequest> relayed;
    synchronized (RELAYED) {
      relayed = List.copyOf(RELAYED);
    }
    for (RecordedRequest request : relayed) {
      out.append("=== relayed\n")
          .append(request.getMethod())
          .append(' ')
          .append(request.getPath())
          .append('\n');
      Map<String, String> headers = new TreeMap<>();
      for (String name : request.getHeaders().names()) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (!UNRECORDED_RELAY_HEADERS.containsKey(lower)) {
          headers.put(lower, String.join(", ", request.getHeaders().values(name)));
        }
      }
      headers.forEach((name, value) -> out.append(name).append(": ").append(value).append('\n'));
      String body = request.getBody().readUtf8();
      if (!body.isEmpty()) {
        out.append(body).append('\n');
      }
    }
    out.append("=== response\n").append(response.getStatus()).append('\n');
    for (String name : new TreeSet<>(response.getHeaderNames())) {
      out.append(name.toLowerCase(Locale.ROOT))
          .append(": ")
          .append(String.join(", ", response.getHeaders(name)))
          .append('\n');
    }
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    if (call.path().startsWith("/openapi.json") || call.path().startsWith("/schemas/")) {
      body =
          "sha-256 "
              + HexFormat.of()
                  .formatHex(
                      MessageDigest.getInstance("SHA-256")
                          .digest(body.getBytes(StandardCharsets.UTF_8)));
    }
    out.append(body).append('\n');
    return normalise(out.toString(), response);
  }

  /**
   * Replaces the volatile values of a rendering by named placeholders.
   *
   * @param rendering the rendering
   * @param response the client's answer, which carries the correlation id
   * @return the normalised rendering
   */
  private @NotNull String normalise(
      @NotNull String rendering, @NotNull MockHttpServletResponse response) {
    String out = rendering.replace(thumbprint, "<thumbprint>");
    out = out.replace(String.valueOf(issuedAt.getEpochSecond()), "<connected-at>");
    String correlationId = response.getHeader("X-Correlation-Id");
    if (correlationId != null && !correlationId.isBlank()) {
      out = out.replace(correlationId, "<correlation-id>");
    }
    String nonce = response.getHeader("DPoP-Nonce");
    if (nonce != null && !nonce.isBlank()) {
      out = out.replace(nonce, "<dpop-nonce>");
    }
    out =
        out.replaceAll(
            "(?m)^((?:x-exchange-)?idempotency-key): test-[0-9a-f-]{36}$", "$1: <idempotency-key>");
    out =
        out.replaceAll(
            "(?m)^(ratelimit: limit=\\d+), remaining=\\d+, reset=\\d+$",
            "$1, remaining=<remaining>, reset=<reset>");
    return out;
  }

  /**
   * Compares a rendering with its committed golden, writing the rendering for review when they
   * differ.
   *
   * @param name the golden's name
   * @param observed the rendering
   * @return {@code true} when both are identical
   * @throws IOException if a file cannot be read or written
   */
  private static boolean matches(@NotNull String name, @NotNull String observed)
      throws IOException {
    if (observed.equals(golden(name))) {
      return true;
    }
    Files.createDirectories(OBSERVED);
    Files.writeString(OBSERVED.resolve(name + ".golden"), observed, StandardCharsets.UTF_8);
    return false;
  }

  /**
   * Reads a committed golden, its line endings normalised to {@code \n}.
   *
   * @param name the golden's name
   * @return its text, or {@code null} when it is not committed
   * @throws IOException if it cannot be read
   */
  private static @Nullable String golden(@NotNull String name) throws IOException {
    Path golden = GOLDEN.resolve(name + ".golden");
    return Files.exists(golden)
        ? Files.readString(golden, StandardCharsets.UTF_8).replace("\r\n", "\n")
        : null;
  }

  /**
   * Reads the relay outcome counter of the test client.
   *
   * @param outcome the outcome
   * @return the count, {@code 0} before the first one
   */
  private double relayOutcomes(@NotNull String outcome) {
    Counter counter =
        meterRegistry
            .find(MetricNames.EXCHANGE_RELAY)
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .tag(MetricNames.TAG_CLIENT_ID, ExchangeTestSupport.CLIENT)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  /**
   * Asserts that the backend stub received exactly the given operations.
   *
   * @param expected {@code METHOD /api/v1/exchange/...}
   */
  private static void assertRelayedOperations(@NotNull Set<String> expected) {
    Set<String> relayed;
    synchronized (RELAYED) {
      relayed = new TreeSet<>(RELAYED_OPERATIONS);
    }
    assertThat(relayed).isEqualTo(new TreeSet<>(expected));
  }

  /**
   * Returns a recorded request's path without its query, an id segment as the seam's {@code {id}}
   * and a snapshot page's version and page as {@value #SNAPSHOT_PAGE_TEMPLATE}.
   *
   * @param request the request the stub received
   * @return the path template
   */
  private static @NotNull String pathOf(@NotNull RecordedRequest request) {
    String path = request.getPath() == null ? "" : request.getPath();
    int query = path.indexOf('?');
    String withIds =
        ID_SEGMENT.matcher(query < 0 ? path : path.substring(0, query)).replaceAll("/{id}");
    return SNAPSHOT_PAGE.matcher(withIds).replaceAll(SNAPSHOT_PAGE_TEMPLATE);
  }

  /**
   * Tells whether a recorded request carries a feed cursor.
   *
   * @param request the request the stub received
   * @return {@code true} for a {@code cursor} query parameter that starts with {@code f1.}
   */
  private static boolean readsFeed(@NotNull RecordedRequest request) {
    String path = request.getPath() == null ? "" : request.getPath();
    return path.contains("?cursor=f1.") || path.contains("&cursor=f1.");
  }

  /**
   * Builds a JSON answer of the stub.
   *
   * @param status the status
   * @param body the body
   * @return the answer
   */
  private static @NotNull MockResponse json(int status, @NotNull String body) {
    return new MockResponse()
        .setResponseCode(status)
        .setHeader("Content-Type", status >= 400 ? "application/problem+json" : "application/json")
        .setBody(body);
  }

  /**
   * Reads a published fixture.
   *
   * @param relative the path below the fixture root
   * @return its text
   * @throws IOException if it cannot be read
   */
  private static @NotNull String fixture(@NotNull String relative) throws IOException {
    return Files.readString(ExchangeTestSupport.EXAMPLES.resolve(relative), StandardCharsets.UTF_8);
  }

  /**
   * A stock change set that sets one lot.
   *
   * @return the change set
   * @throws IOException if the fixture cannot be read
   */
  private static @NotNull String stockSet() throws IOException {
    return fixture("change-set--stockChangeSet/valid/set.json");
  }

  /**
   * A read below the gateway prefix.
   *
   * @param path the path and query below {@code /exchange/v1}
   * @return the call
   */
  private static @NotNull Call get(@NotNull String path) {
    return new Call(HttpMethod.GET, path, null, Map.of());
  }

  /**
   * A conditional read below the gateway prefix.
   *
   * @param path the path below {@code /exchange/v1}
   * @param ifNoneMatch the {@code If-None-Match} the client sends
   * @return the call
   */
  private static @NotNull Call getIfNoneMatch(@NotNull String path, @NotNull String ifNoneMatch) {
    return new Call(HttpMethod.GET, path, null, Map.of(HttpHeaders.IF_NONE_MATCH, ifNoneMatch));
  }

  /**
   * A write below the gateway prefix.
   *
   * @param path the path below {@code /exchange/v1}
   * @param body the JSON body
   * @return the call
   */
  private static @NotNull Call post(@NotNull String path, @NotNull String body) {
    return new Call(HttpMethod.POST, path, body, Map.of());
  }

  /**
   * One client call.
   *
   * @param method the method
   * @param path the path and query below {@code /exchange/v1}
   * @param body the JSON body, or {@code null}
   * @param headers further request headers by name, recorded in name order
   */
  private record Call(
      @NotNull HttpMethod method,
      @NotNull String path,
      @Nullable String body,
      @NotNull Map<String, String> headers) {}
}
