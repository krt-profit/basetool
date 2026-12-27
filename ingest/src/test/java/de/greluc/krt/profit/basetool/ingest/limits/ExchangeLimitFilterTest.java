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

package de.greluc.krt.profit.basetool.ingest.limits;

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ACCOUNT_CHECK;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.BLUEPRINT_CHANGES;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.CLIENT;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.STOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeAnswerCode;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.observability.UserIdMdcFilter;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers.Admission;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import de.greluc.krt.profit.basetool.ingest.support.LogCapture;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * The exchange's limits end to end through the gates (REQ-XCH-023), on the probe routes, on the
 * member's loaner routes and on the catalogue with the backend relay mocked (REQ-XCH-058,
 * REQ-XCH-060, REQ-CATX-014).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Import(ExchangeTestSupport.ProbeRoutes.class)
@TestPropertySource(
    properties = {
      "app.exchange.limits.member-per-minute=2",
      "app.exchange.limits.client-per-minute=1000",
      "app.exchange.limits.writes-per-day=1",
      "app.exchange.limits.account-checks-per-hour=1",
      "app.exchange.limits.catalog-member-per-minute=3",
      "app.exchange.limits.catalog-transfers-per-day=4"
    })
class ExchangeLimitFilterTest {

  private static final String TOKEN = "limit-token";
  private static final Set<String> GRANTS =
      Set.of(
          "exchange.connect",
          "exchange.stock.read",
          "exchange.blueprints.write",
          "exchange.hangar.read",
          "exchange.hangar.write",
          "exchange.catalog.manufacturers.read",
          "exchange.traderoutes.plan");
  private static final String CATALOG_ENTRY = "/exchange/v1/catalog/manufacturers";
  private static final String CATALOG_PAGE = CATALOG_ENTRY + "/v/7/1";
  private static final String BACKEND_CATALOG_ENTRY =
      "/api/v1/exchange/catalog/domains/manufacturers";
  private static final String BACKEND_CATALOG_PAGE = BACKEND_CATALOG_ENTRY + "/v/7/1";
  private static final String LOANERS = "/exchange/v1/me/loaners";
  private static final String LOANER_CHANGES = LOANERS + "/changes";
  private static final String EMPTY_LOANER_PAGE =
      "{\"items\":[],\"removed\":[],\"nextCursor\":null,\"hasMore\":false}";
  private static final String CHANGE_RESULT =
      "{\"dryRun\":false,\"applied\":4,\"unchanged\":0,\"notApplied\":0,\"results\":[]}";

  @Autowired private WebApplicationContext context;
  @Autowired private MeterRegistry meterRegistry;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeQuotas quotas;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ExchangeRelay relay;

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
                String.join(" ", GRANTS),
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registry(true, true, GRANTS, null));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
    when(idempotency.claim(anyString())).thenReturn(Optional.of("claim-token"));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any())).thenReturn(true);
    when(budget.settle(
            anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any()))
        .thenReturn(true);
    when(quotas.secondsUntilTomorrow()).thenReturn(3600L);
  }

  @Test
  void theMemberBucketAdmitsItsLimitThenRefusesWithRetryAfter() throws Exception {
    call(HttpMethod.GET, STOCK)
        .andExpect(status().isOk())
        .andExpect(header().string(ExchangeLimitFilter.RATE_LIMIT_POLICY, "2;w=60"))
        .andExpect(
            header().string(ExchangeLimitFilter.RATE_LIMIT, "limit=2, remaining=1, reset=30"));
    call(HttpMethod.GET, STOCK).andExpect(status().isOk());
    call(HttpMethod.GET, STOCK)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void theDailyJobCapIsCountedOnceUnderItsReasonAndClient() throws Exception {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithEveryArea(GRANTS, null, 5));
    when(quotas.countTradeRouteJob(CLIENT, member)).thenReturn(301L);
    double before = refused("daily_cap");

    call(HttpMethod.POST, "/exchange/v1/trade-routes/jobs/search")
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3600"))
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_DAILY_CAP"));

    assertThat(refused("daily_cap") - before).isEqualTo(1.0);
  }

  private double refused(String reason) {
    return meterRegistry
        .counter(
            MetricNames.EXCHANGE_REFUSED,
            MetricNames.TAG_REASON,
            reason,
            MetricNames.TAG_CLIENT_ID,
            CLIENT)
        .count();
  }

  @Test
  void theClientsOverrideRaisesTheMemberLimit() throws Exception {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(GRANTS, null, 5));

    for (int i = 0; i < 5; i++) {
      call(HttpMethod.GET, STOCK).andExpect(status().isOk());
    }
    call(HttpMethod.GET, STOCK).andExpect(status().isTooManyRequests());
  }

  @Test
  void writesCountAgainstTheDailyQuota() throws Exception {
    when(quotas.countWrite(CLIENT, member))
        .thenReturn(new ExchangeQuotas.Counted("q", 1L))
        .thenReturn(new ExchangeQuotas.Counted("q", 2L));

    call(HttpMethod.POST, BLUEPRINT_CHANGES).andExpect(status().isOk());
    call(HttpMethod.POST, BLUEPRINT_CHANGES)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3600"))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
  }

  @Test
  void readsDoNotTouchTheQuota() throws Exception {
    call(HttpMethod.GET, STOCK).andExpect(status().isOk());

    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void anUncountableQuotaFailsClosed() throws Exception {
    when(quotas.countWrite(CLIENT, member))
        .thenThrow(new ExchangeUnavailableException("down", null));

    call(HttpMethod.POST, BLUEPRINT_CHANGES)
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void theAccountCheckHasItsOwnHourlyLimit() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                200, JsonMapper.builder().build().readTree("{\"result\":\"match\"}"), null, null));
    String body = "{\"handle\":\"Cutter_Pilot\"}";

    ExchangeTestSupport.call(mockMvc, key, TOKEN, HttpMethod.POST, ACCOUNT_CHECK, body, null)
        .andExpect(status().isOk());
    ExchangeTestSupport.call(mockMvc, key, TOKEN, HttpMethod.POST, ACCOUNT_CHECK, body, null)
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    verify(relay, times(1)).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theLoanerFeedCountsAgainstTheMemberBucket() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), anyString(), any(), any(), any()))
        .thenReturn(ExchangeTestSupport.ok(EMPTY_LOANER_PAGE));

    call(HttpMethod.GET, LOANERS)
        .andExpect(status().isOk())
        .andExpect(header().string(ExchangeLimitFilter.RATE_LIMIT_POLICY, "2;w=60"));
    call(HttpMethod.GET, LOANERS).andExpect(status().isOk());
    call(HttpMethod.GET, LOANERS)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    verify(relay, times(2)).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aLoanerChangeSetCountsAgainstTheMemberBucket() throws Exception {
    when(quotas.countWrite(CLIENT, member)).thenReturn(new ExchangeQuotas.Counted("q", 1L));
    when(relay.forward(eq(HttpMethod.POST), anyString(), any(), any(), any(), any()))
        .thenReturn(ExchangeTestSupport.ok(CHANGE_RESULT));

    changeLoaners().andExpect(status().isOk());
    changeLoaners().andExpect(status().isOk());
    changeLoaners()
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    verify(relay, times(2)).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aLoanerChangeSetOfFourOpsCountsOnceAgainstTheDailyQuota() throws Exception {
    when(quotas.countWrite(CLIENT, member))
        .thenReturn(new ExchangeQuotas.Counted("q", 1L))
        .thenReturn(new ExchangeQuotas.Counted("q", 2L));
    when(relay.forward(eq(HttpMethod.POST), anyString(), any(), any(), any(), any()))
        .thenReturn(ExchangeTestSupport.ok(CHANGE_RESULT));

    changeLoaners().andExpect(status().isOk());
    changeLoaners()
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3600"))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
    verify(quotas, times(2)).countWrite(CLIENT, member);
    verify(quotas, never()).countFurtherOps(any(), anyLong());
    verify(relay, times(1)).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void catalogueReadsHaveTheirOwnBucketBesideTheGeneralOne() throws Exception {
    relayCatalogPage();
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.FREE);
    call(HttpMethod.GET, STOCK).andExpect(status().isOk());
    call(HttpMethod.GET, STOCK).andExpect(status().isOk());
    call(HttpMethod.GET, STOCK).andExpect(status().isTooManyRequests());

    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isOk())
        .andExpect(header().string(ExchangeLimitFilter.RATE_LIMIT_POLICY, "3;w=60"))
        .andExpect(
            header().string(ExchangeLimitFilter.RATE_LIMIT, "limit=3, remaining=2, reset=20"));
    call(HttpMethod.GET, CATALOG_PAGE).andExpect(status().isOk());
    call(HttpMethod.GET, CATALOG_PAGE).andExpect(status().isOk());
    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void theClientsCatalogueOverridesReplaceTheDefaults() throws Exception {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithCatalogLimits(GRANTS, 1, 50, 7));
    relayCatalogPage();
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.COUNTED);

    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isOk())
        .andExpect(header().string(ExchangeLimitFilter.RATE_LIMIT_POLICY, "1;w=60"));
    call(HttpMethod.GET, CATALOG_PAGE).andExpect(status().isTooManyRequests());
    verify(catalogTransfers).admitVersion(any(), any(), eq("7"), eq(7));
  }

  @Test
  void aPageCountsItsVersionAgainstTheDomainsDailyCapAndTheEntryDoesNot() throws Exception {
    relayCatalogPage();
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_CATALOG_ENTRY), isNull(), any(), any()))
        .thenReturn(
            ExchangeTestSupport.ok(
                ExchangeTestSupport.example(
                    "catalog-entry--member/valid/manufacturers-member.json")));
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.COUNTED);

    call(HttpMethod.GET, CATALOG_ENTRY).andExpect(status().isOk());
    verify(catalogTransfers, never()).admitVersion(any(), any(), anyString(), anyInt());

    call(HttpMethod.GET, CATALOG_PAGE).andExpect(status().isOk());
    verify(catalogTransfers)
        .admitVersion(
            any(),
            eq(new ExchangeCatalogTransfers.Scope(CLIENT, member, "manufacturers", "member")),
            eq("7"),
            eq(4));
    verify(catalogTransfers, never()).refund(any());
    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void anExhaustedCapIsQuotaExceededUntilTomorrowBeforeTheRelay() throws Exception {
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.EXHAUSTED);

    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3600"))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void anUncountableCapFailsClosed() throws Exception {
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenThrow(new ExchangeUnavailableException("down", null));

    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "30"))
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aPageNotAnsweredWithOkGivesItsTransferBack() throws Exception {
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.COUNTED);
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_CATALOG_PAGE), isNull(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                410, null, "CATALOG_VERSION_EXPIRED", "The catalogue version expired."));

    call(HttpMethod.GET, CATALOG_PAGE).andExpect(status().isGone());

    verify(catalogTransfers).refund(any());
  }

  @Test
  void catalogueReadsAreCountedByOutcomeAndLoggedUnderThePseudonymOnly() throws Exception {
    relayCatalogPage();
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.FREE);
    double okBefore = catalogRequests("ok");
    double limitedBefore = catalogRequests("rate_limited");

    List<ILoggingEvent> events =
        LogCapture.captureAll(
            Level.INFO,
            () -> {
              for (int i = 0; i < 4; i++) {
                call(HttpMethod.GET, CATALOG_PAGE);
              }
            });

    assertThat(catalogRequests("ok") - okBefore).isEqualTo(3.0);
    assertThat(catalogRequests("rate_limited") - limitedBefore).isEqualTo(1.0);
    assertThat(events)
        .filteredOn(event -> event.getFormattedMessage().startsWith("catalog read"))
        .hasSize(4)
        .allSatisfy(event ->
            assertThat(event.getMDCPropertyMap().get("userId"))
                .matches(UserIdMdcFilter.PSEUDONYM_PREFIX + "[0-9a-f]{16}"));
    assertThat(events)
        .isNotEmpty()
        .allSatisfy(event -> {
          assertThat(event.getFormattedMessage()).doesNotContain(member);
          assertThat(event.getMDCPropertyMap().values()).doesNotContain(member);
        });
  }

  @Test
  void aRefusalNotesItsCodeOnTheRequest() throws Exception {
    when(catalogTransfers.admitVersion(any(), any(), anyString(), anyInt()))
        .thenReturn(Admission.EXHAUSTED);

    call(HttpMethod.GET, CATALOG_PAGE)
        .andExpect(status().isTooManyRequests())
        .andExpect(request().attribute(ExchangeAnswerCode.ATTRIBUTE, "QUOTA_EXCEEDED"));
  }

  @Test
  void theResetEstimateRoundsUp() {
    assertThat(ExchangeLimitFilter.secondsUntilFull(120, 120)).isZero();
    assertThat(ExchangeLimitFilter.secondsUntilFull(120, 119)).isEqualTo(1L);
    assertThat(ExchangeLimitFilter.secondsUntilFull(2, 0)).isEqualTo(60L);
  }

  /**
   * Reads the member's client's manufacturers catalogue requests of one outcome.
   *
   * @param outcome the outcome label
   * @return the count so far
   */
  private double catalogRequests(@NotNull String outcome) {
    return meterRegistry
        .get(MetricNames.EXCHANGE_CATALOG_REQUESTS)
        .tags(
            MetricNames.TAG_CLIENT_ID,
            CLIENT,
            MetricNames.TAG_DOMAIN,
            "manufacturers",
            MetricNames.TAG_VARIANT,
            "member",
            MetricNames.TAG_OUTCOME,
            outcome)
        .counter()
        .count();
  }

  /**
   * Sends one DPoP-bound request as the member.
   *
   * @param method the method
   * @param path the path
   * @return the result
   * @throws Exception if the request fails
   */
  private @NotNull ResultActions call(@NotNull HttpMethod method, @NotNull String path)
      throws Exception {
    return ExchangeTestSupport.call(mockMvc, key, TOKEN, method, path, null, null);
  }

  /**
   * Answers the manufacturers page of version 7 from the mocked backend with a published page.
   *
   * @throws Exception if the example cannot be read
   */
  private void relayCatalogPage() throws Exception {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND_CATALOG_PAGE), isNull(), any(), any()))
        .thenReturn(
            ExchangeTestSupport.ok(
                ExchangeTestSupport.example(
                    "catalog-page--manufacturersPage/valid/first-page.json")));
  }

  /**
   * Posts the published loaner change set of four ops as the member, with a fresh DPoP proof and
   * idempotency key.
   *
   * @return the result
   * @throws Exception if the example cannot be read or the request fails
   */
  private @NotNull ResultActions changeLoaners() throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.POST,
        LOANER_CHANGES,
        ExchangeTestSupport.example("change-set--loanerChangeSet/valid/update-hide-show.json"),
        null);
  }
}
