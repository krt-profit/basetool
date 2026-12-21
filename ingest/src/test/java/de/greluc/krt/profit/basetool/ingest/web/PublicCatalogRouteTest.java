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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.PublicCatalogRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The anonymous public catalogue, switched on in the test profile, with the backend relay mocked
 * (REQ-CATX-016): the entry point and pages checked against the public schemas, their public
 * caching, a member answer refused, any credential ignored, and every other path or method below
 * {@code /catalog} refused before the relay; the daily transfer cap on a would-be {@code 200} of an
 * entry point, failing closed without its counter, and the route's metrics (REQ-CATX-017).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class PublicCatalogRouteTest {

  private static final String ENTRY = "/catalog/v1/public/manufacturers";
  private static final String PAGE = ENTRY + "/v/3/1";
  private static final String PUBLIC_ENTRY =
      "catalog-entry--public/valid/manufacturers-before-first-import.json";
  private static final String MEMBER_ENTRY =
      "catalog-entry--member/valid/manufacturers-member.json";
  private static final String PUBLIC_PAGE =
      "catalog-page--manufacturersPublicPage/valid/first-page.json";
  private static final String MEMBER_PAGE = "catalog-page--manufacturersPage/valid/first-page.json";
  private static final String ETAG = "\"1\"";

  @Autowired private WebApplicationContext context;

  @Autowired private MeterRegistry meterRegistry;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService stagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeRelay relay;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeQuotas quotas;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * Names the relay of one public read, for stubbing within {@code when(...)}.
   *
   * @param path the path below the backend's public catalogue domains
   * @return the stubbed call's result
   */
  private ExchangeRelay.Result forwarded(String path) {
    return relay.forwardAsGateway(eq(PublicCatalogRelay.BACKEND + path), any());
  }

  @Test
  void theEntryIsRelayedCheckedTaggedAndCachedPublicly() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));

    mockMvc
        .perform(get(ENTRY))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG))
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.ENTRY_CACHE_CONTROL))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(header().exists("Content-Security-Policy"))
        .andExpect(jsonPath("$.variant").value("PUBLIC"))
        .andExpect(jsonPath("$.pages[0]").value("/catalog/v1/public/manufacturers/v/1/1"));
    verify(relay).countPassedOn(MetricNames.EXCHANGE_CLIENT_NONE);
  }

  @Test
  void aMatchingIfNoneMatchIsAnsweredWithNotModified() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));

    mockMvc
        .perform(get(ENTRY).header(HttpHeaders.IF_NONE_MATCH, ETAG))
        .andExpect(status().isNotModified())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG))
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.ENTRY_CACHE_CONTROL))
        .andExpect(content().string(""));
  }

  @Test
  void headIsAnsweredLikeGet() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));

    mockMvc
        .perform(head(ENTRY))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, ETAG));
  }

  @Test
  void aCredentialSentAlongIsIgnoredAndNeverRefused() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));

    mockMvc
        .perform(
            get(ENTRY)
                .header(HttpHeaders.AUTHORIZATION, "DPoP not-a-token")
                .header("DPoP", "not-a-proof"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get(ENTRY).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-token"))
        .andExpect(status().isOk());
    verify(jwtDecoder, never()).decode(anyString());
  }

  @Test
  void theQueryStringIsNeverRelayedAndNoCorsHeaderIsSent() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));

    mockMvc
        .perform(get(ENTRY + "?version=7&page=2").header(HttpHeaders.ORIGIN, "https://example.org"))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    verify(relay).forwardAsGateway(eq(PublicCatalogRelay.BACKEND + "manufacturers"), any());
  }

  @Test
  void aMemberEntryIsARelayFailureThatIsNeverCached() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(MEMBER_ENTRY)));

    mockMvc
        .perform(get(ENTRY))
        .andExpect(status().isBadGateway())
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
    verify(relay).countContractBroken(MetricNames.EXCHANGE_CLIENT_NONE);
  }

  @Test
  void aPageIsRelayedCheckedAndCachedAsImmutable() throws Exception {
    when(forwarded("manufacturers/v/3/1")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_PAGE)));

    mockMvc
        .perform(get(PAGE))
        .andExpect(status().isOk())
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.PAGE_CACHE_CONTROL))
        .andExpect(jsonPath("$.variant").value("PUBLIC"));
  }

  @Test
  void aMemberPageIsARelayFailure() throws Exception {
    when(forwarded("manufacturers/v/3/1")).thenReturn(ok(ExchangeTestSupport.example(MEMBER_PAGE)));

    mockMvc
        .perform(get(PAGE))
        .andExpect(status().isBadGateway())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "items",
        "blueprints",
        "commodities",
        "blueprint-pools",
        "contracts",
        "contract-scenarios",
        "factions",
        "ships",
        "loadouts",
        "starmap"
      })
  void everyDomainsEntryIsRelayedToItsOwnBackendPath(String slug) throws Exception {
    when(forwarded(slug))
        .thenReturn(
            ok(
                ExchangeTestSupport.example(PUBLIC_ENTRY)
                    .replace("\"manufacturers\"", "\"" + slug + "\"")
                    .replace("/public/manufacturers/", "/public/" + slug + "/")));

    mockMvc
        .perform(get(PublicCatalogRoutes.GATEWAY + "/" + slug))
        .andExpect(status().isOk())
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.ENTRY_CACHE_CONTROL))
        .andExpect(jsonPath("$.domain").value(slug))
        .andExpect(jsonPath("$.pages[0]").value("/catalog/v1/public/" + slug + "/v/1/1"));
    verify(relay).forwardAsGateway(eq(PublicCatalogRelay.BACKEND + slug), any());
  }

  @ParameterizedTest
  @CsvSource({
    "items, catalog-page--itemsPublicPage/valid/first-page.json",
    "blueprints, catalog-page--blueprintsPublicPage/valid/first-page.json",
    "commodities, catalog-page--commoditiesPublicPage/valid/first-page.json",
    "blueprint-pools, catalog-page--blueprintPoolsPublicPage/valid/first-page.json",
    "contracts, catalog-page--contractsPublicPage/valid/first-page.json",
    "contract-scenarios, catalog-page--contractScenariosPublicPage/valid/first-page.json",
    "factions, catalog-page--factionsPublicPage/valid/first-page.json",
    "ships, catalog-page--shipsPublicPage/valid/first-page.json",
    "loadouts, catalog-page--loadoutsPublicPage/valid/first-page.json",
    "starmap, catalog-page--starmapPublicPage/valid/first-page.json"
  })
  void everyDomainsPageIsRelayedToItsOwnBackendPathAndChecked(String slug, String example)
      throws Exception {
    when(forwarded(slug + "/v/3/1")).thenReturn(ok(ExchangeTestSupport.example(example)));

    mockMvc
        .perform(get(PublicCatalogRoutes.GATEWAY + "/" + slug + "/v/3/1"))
        .andExpect(status().isOk())
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.PAGE_CACHE_CONTROL))
        .andExpect(jsonPath("$.domain").value(slug))
        .andExpect(jsonPath("$.variant").value("PUBLIC"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "blueprints",
        "commodities",
        "blueprint-pools",
        "contracts",
        "contract-scenarios",
        "factions",
        "ships",
        "loadouts",
        "starmap"
      })
  void anotherDomainsPageIsARelayFailure(String slug) throws Exception {
    when(forwarded(slug + "/v/3/1")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_PAGE)));

    mockMvc
        .perform(get(PublicCatalogRoutes.GATEWAY + "/" + slug + "/v/3/1"))
        .andExpect(status().isBadGateway())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
  }

  @Test
  void aMalformedVersionOrPageIsNotFoundBeforeTheRelay() throws Exception {
    for (String path : List.of(ENTRY + "/v/0/1", ENTRY + "/v/07/1", ENTRY + "/v/7/x")) {
      mockMvc
          .perform(get(path))
          .andExpect(status().isNotFound())
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    verify(relay, never()).forwardAsGateway(anyString(), any());
  }

  @Test
  void anExpiredVersionIsCachedForAnHour() throws Exception {
    when(forwarded("manufacturers/v/3/1"))
        .thenReturn(
            new ExchangeRelay.Result(
                410,
                null,
                "CATALOG_VERSION_EXPIRED",
                "The catalogue version expired; fetch the entry point again."));

    mockMvc
        .perform(get(PAGE))
        .andExpect(status().isGone())
        .andExpect(
            header().string(HttpHeaders.CACHE_CONTROL, PublicCatalogController.GONE_CACHE_CONTROL))
        .andExpect(jsonPath("$.code").value("CATALOG_VERSION_EXPIRED"));
  }

  @Test
  void theBackendsGlobalSwitchIsPassedOnAndNeverCached() throws Exception {
    when(forwarded("manufacturers"))
        .thenReturn(
            new ExchangeRelay.Result(503, null, "EXCHANGE_DISABLED", "The exchange is off."));

    mockMvc
        .perform(get(ENTRY))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("EXCHANGE_DISABLED"));
  }

  @Test
  void everyOtherPathOrMethodBelowTheSurfaceIsNotFoundBeforeTheRelay() throws Exception {
    for (String path :
        List.of(
            "/catalog",
            "/catalog/v1/public",
            "/catalog/v1/public/hangars",
            "/catalog/v1/public/shops",
            "/catalog/v1/public/shops/v/7/1",
            "/catalog/v1/public/items/",
            "/catalog/v1/public/items/v/7",
            "/catalog/v2/public/items")) {
      mockMvc
          .perform(get(path))
          .andExpect(status().isNotFound())
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    mockMvc.perform(post(ENTRY)).andExpect(status().isNotFound());
    mockMvc
        .perform(
            options(ENTRY)
                .header(HttpHeaders.ORIGIN, "https://example.org")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
        .andExpect(status().isNotFound())
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    verify(relay, never()).forwardAsGateway(anyString(), any());
  }

  @Test
  void anEntryOverTheDailyCapIsRefusedUntilTheNextDayAndNeverCached() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));
    when(quotas.countPublicTransfer(anyString(), eq("manufacturers"), anyString(), any()))
        .thenReturn(51L);

    mockMvc
        .perform(get(ENTRY).with(from("198.51.100.1")))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));
  }

  @Test
  void aConditionalRequestStillPassesAndIsNeverCounted() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));
    when(quotas.countPublicTransfer(anyString(), anyString(), anyString(), any())).thenReturn(51L);

    mockMvc
        .perform(get(ENTRY).with(from("198.51.100.2")).header(HttpHeaders.IF_NONE_MATCH, ETAG))
        .andExpect(status().isNotModified());
    verify(quotas, never()).countPublicTransfer(anyString(), anyString(), anyString(), any());
  }

  @Test
  void aPageIsNeverCounted() throws Exception {
    when(forwarded("manufacturers/v/3/1")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_PAGE)));

    mockMvc.perform(get(PAGE).with(from("198.51.100.3"))).andExpect(status().isOk());
    verify(quotas, never()).countPublicTransfer(anyString(), anyString(), anyString(), any());
  }

  @Test
  void anEntryTheCapCannotCountIsRefusedForThirtySeconds() throws Exception {
    when(forwarded("items"))
        .thenReturn(
            ok(
                ExchangeTestSupport.example(PUBLIC_ENTRY)
                    .replace("\"manufacturers\"", "\"items\"")
                    .replace("/public/manufacturers/", "/public/items/")));
    when(quotas.countPublicTransfer(anyString(), eq("items"), anyString(), any()))
        .thenThrow(new ExchangeUnavailableException("Redis is down.", null));

    mockMvc
        .perform(get(PublicCatalogRoutes.GATEWAY + "/items").with(from("198.51.100.4")))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "30"))
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void everyRequestIsCountedByDomainAndOutcome() throws Exception {
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(PUBLIC_ENTRY)));
    double transfers = transfers();
    double ok = requests("manufacturers", "ok");
    double notFound = requests("unknown", "not_found");
    double contractBroken = requests("manufacturers", "contract_broken");

    mockMvc.perform(get(ENTRY).with(from("198.51.100.5"))).andExpect(status().isOk());
    mockMvc
        .perform(get("/catalog/v1/public/hangars").with(from("198.51.100.5")))
        .andExpect(status().isNotFound());
    when(forwarded("manufacturers")).thenReturn(ok(ExchangeTestSupport.example(MEMBER_ENTRY)));
    mockMvc.perform(get(ENTRY).with(from("198.51.100.5"))).andExpect(status().isBadGateway());

    assertThat(transfers()).isEqualTo(transfers + 1);
    assertThat(requests("manufacturers", "ok")).isEqualTo(ok + 1);
    assertThat(requests("unknown", "not_found")).isEqualTo(notFound + 1);
    assertThat(requests("manufacturers", "contract_broken")).isEqualTo(contractBroken + 1);
  }

  /**
   * Sends a request from the given address, as Tomcat resolved it.
   *
   * @param remoteAddress the address
   * @return the post-processor
   */
  private static RequestPostProcessor from(String remoteAddress) {
    return request -> {
      request.setRemoteAddr(remoteAddress);
      return request;
    };
  }

  /**
   * Reads one request series of the route.
   *
   * @param domain the domain label
   * @param outcome the outcome label
   * @return its count
   */
  private double requests(String domain, String outcome) {
    return meterRegistry
        .get(MetricNames.CATALOG_PUBLIC_REQUESTS)
        .tags(MetricNames.TAG_DOMAIN, domain, MetricNames.TAG_OUTCOME, outcome)
        .counter()
        .count();
  }

  /**
   * Reads the manufacturers transfers.
   *
   * @return their count
   */
  private double transfers() {
    return meterRegistry
        .get(MetricNames.CATALOG_PUBLIC_TRANSFERS)
        .tags(MetricNames.TAG_DOMAIN, "manufacturers")
        .counter()
        .count();
  }
}
