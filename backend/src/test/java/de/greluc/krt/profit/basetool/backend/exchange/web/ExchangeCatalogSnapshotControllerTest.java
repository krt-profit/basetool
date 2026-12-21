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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogDomain;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogPage;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogPageRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVersion;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVersionRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The catalogue snapshot routes of the member variant (REQ-CATX-001, -004, -005, -007). */
@SpringBootTest
@Transactional
class ExchangeCatalogSnapshotControllerTest {

  private static final String PATH = "/api/v1/exchange/catalog/domains/manufacturers";
  private static final UUID MEMBER = UUID.fromString("44444444-4444-4444-4444-4444444440c7");
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String SCOPE = "exchange.connect,exchange.catalog.manufacturers.read";
  private static final String PAGE_BODY =
      "{\"domain\":\"manufacturers\",\"variant\":\"MEMBER\",\"version\":2,\"page\":1,"
          + "\"pageCount\":1,\"rows\":[]}";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private ExchangeCatalogVersionRepository versions;
  @Autowired private ExchangeCatalogPageRepository pages;

  private MockMvc mockMvc;
  private ExchangeClient client;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    User member = new User();
    member.setId(MEMBER);
    member.setUsername("exchange-catalog-reader");
    member.setApprovalStatus(ApprovalStatus.ACTIVE);
    member.setInKeycloak(true);
    member.setRoles(
        new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    userRepository.saveAndFlush(member);
    client = new ExchangeClient();
    client.setClientId("versekit-test");
    client.setDisplayName("VerseKit");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.CATALOG_MANUFACTURERS_READ));
    clientRepository.saveAndFlush(client);
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
    versions.deleteAll();
    versions.flush();
  }

  @Test
  void theEntryPointOfTheCurrentMemberVersionIsServed() throws Exception {
    version(1L, Instant.now().minus(Duration.ofDays(1)));
    version(2L, null);

    mockMvc
        .perform(relayed(PATH, SCOPE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2))
        .andExpect(jsonPath("$.variant").value("MEMBER"));
  }

  @Test
  void aPageOfAReadableVersionIsServedAsStored() throws Exception {
    version(2L, null);

    mockMvc
        .perform(relayed(PATH + "/v/2/1", SCOPE))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/json"))
        .andExpect(content().string(PAGE_BODY));
  }

  @Test
  void aSupersededVersionWithinSevenDaysIsStillServed() throws Exception {
    version(1L, Instant.now().minus(Duration.ofDays(6)));
    version(2L, null);

    mockMvc.perform(relayed(PATH + "/v/1/1", SCOPE)).andExpect(status().isOk());
  }

  @Test
  void anExpiredOrPurgedOlderVersionIsGone() throws Exception {
    version(2L, Instant.now().minus(Duration.ofDays(8)));
    version(3L, null);

    mockMvc
        .perform(relayed(PATH + "/v/2/1", SCOPE))
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("CATALOG_VERSION_EXPIRED"));
    mockMvc
        .perform(relayed(PATH + "/v/1/1", SCOPE))
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("CATALOG_VERSION_EXPIRED"));
  }

  @Test
  void aVersionAheadOfTheCurrentOneOrAPageOutOfRangeIsNotFound() throws Exception {
    version(2L, null);

    mockMvc.perform(relayed(PATH + "/v/3/1", SCOPE)).andExpect(status().isNotFound());
    mockMvc.perform(relayed(PATH + "/v/2/2", SCOPE)).andExpect(status().isNotFound());
  }

  @Test
  void anUnknownDomainIsNoRelayPath() throws Exception {
    mockMvc
        .perform(relayed("/api/v1/exchange/catalog/domains/unknown", SCOPE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACTING_MEMBER_REFUSED"));
  }

  @Test
  void beforeTheFirstBuildTheDomainIsNotReady() throws Exception {
    mockMvc
        .perform(relayed(PATH, SCOPE))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "900"))
        .andExpect(jsonPath("$.code").value("CATALOG_NOT_READY"));
    mockMvc
        .perform(relayed(PATH + "/v/1/1", SCOPE))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CATALOG_NOT_READY"));
  }

  @Test
  void aClientNotGrantedTheDomainIsRefusedWithScopeMissing() throws Exception {
    client.setCapabilities(EnumSet.of(ExchangeCapability.CONNECT));
    clientRepository.saveAndFlush(client);
    version(1L, null);

    mockMvc
        .perform(relayed(PATH, SCOPE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    mockMvc
        .perform(relayed(PATH + "/v/1/1", "exchange.connect"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @Test
  void theItemsDomainIsServedBehindItsOwnCapability() throws Exception {
    version(ExchangeCatalogDomain.ITEMS, 1L, null);
    String items = "/api/v1/exchange/catalog/domains/items";

    mockMvc
        .perform(relayed(items, SCOPE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.CATALOG_ITEMS_READ));
    clientRepository.saveAndFlush(client);
    String itemsScope = "exchange.connect,exchange.catalog.items.read";

    mockMvc
        .perform(relayed(items, itemsScope))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    mockMvc.perform(relayed(items + "/v/1/1", itemsScope)).andExpect(status().isOk());
    mockMvc
        .perform(relayed(PATH, itemsScope))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @ParameterizedTest
  @CsvSource({
    "BLUEPRINTS, blueprints, CATALOG_BLUEPRINTS_READ",
    "COMMODITIES, commodities, CATALOG_COMMODITIES_READ",
    "BLUEPRINT_POOLS, blueprint-pools, CATALOG_BLUEPRINTS_READ",
    "CONTRACTS, contracts, CATALOG_CONTRACTS_READ",
    "CONTRACT_SCENARIOS, contract-scenarios, CATALOG_CONTRACTS_READ",
    "FACTIONS, factions, CATALOG_FACTIONS_READ",
    "SHIPS, ships, CATALOG_SHIPS_READ",
    "LOADOUTS, loadouts, CATALOG_LOADOUTS_READ",
    "STARMAP, starmap, CATALOG_STARMAP_READ",
    "SHOPS, shops, CATALOG_SHOPS_READ"
  })
  void theLaterDomainsAreServedBehindTheirCapability(
      ExchangeCatalogDomain domain, String slug, ExchangeCapability capability) throws Exception {
    version(domain, 1L, null);
    String path = "/api/v1/exchange/catalog/domains/" + slug;
    String scope = "exchange.connect," + capability.getScope();

    mockMvc
        .perform(relayed(path, scope))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    client.setCapabilities(EnumSet.of(ExchangeCapability.CONNECT, capability));
    clientRepository.saveAndFlush(client);

    mockMvc
        .perform(relayed(path, scope))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    mockMvc.perform(relayed(path + "/v/1/1", scope)).andExpect(status().isOk());
    mockMvc
        .perform(relayed(PATH, scope))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  private void version(long number, @Nullable Instant supersededAt) {
    version(ExchangeCatalogDomain.MANUFACTURERS, number, supersededAt);
  }

  private void version(ExchangeCatalogDomain domain, long number, @Nullable Instant supersededAt) {
    ExchangeCatalogVersion version = new ExchangeCatalogVersion();
    version.setId(UUID.randomUUID());
    version.setDomain(domain);
    version.setVariant(ExchangeCatalogVariant.MEMBER);
    version.setVersion(number);
    version.setContentDigest(new byte[32]);
    version.setEntry(
        "{\"domain\":\"manufacturers\",\"variant\":\"MEMBER\",\"version\":" + number + "}");
    version.setRowCount(0);
    version.setPageCount(1);
    version.setMaxPageBytes(PAGE_BODY.length());
    version.setBuiltAt(Instant.now().minus(Duration.ofDays(10)));
    version.setSupersededAt(supersededAt);
    versions.saveAndFlush(version);
    byte[] body = PAGE_BODY.getBytes(StandardCharsets.UTF_8);
    pages.saveAllAndFlush(
        List.of(
            new ExchangeCatalogPage(
                new ExchangeCatalogPage.Key(version.getId(), 1), body, body.length, 0)));
  }

  private static @NotNull MockHttpServletRequestBuilder relayed(
      @NotNull String path, @NotNull String capabilities) {
    return get(path)
        .with(gateway())
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, MEMBER.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, "versekit-test")
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, "k".repeat(43));
  }

  private static @NotNull JwtRequestPostProcessor gateway() {
    return jwt().jwt(token -> token.subject(GATEWAY).claim("azp", "test-ingest-gateway"));
  }
}
