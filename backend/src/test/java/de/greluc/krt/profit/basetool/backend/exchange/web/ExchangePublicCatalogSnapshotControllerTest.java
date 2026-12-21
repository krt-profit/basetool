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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogDomain;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogPage;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogPageRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVersion;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVersionRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The public catalogue snapshot routes the gateway relays in its own name (REQ-CATX-016). */
@SpringBootTest
@Transactional
class ExchangePublicCatalogSnapshotControllerTest {

  private static final String PATH = "/api/v1/exchange/public/catalog/domains/manufacturers";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String MEMBER = "44444444-4444-4444-4444-4444444440c8";
  private static final String PAGE_BODY =
      "{\"domain\":\"manufacturers\",\"variant\":\"PUBLIC\",\"version\":1,\"page\":1,"
          + "\"pageCount\":1,\"rows\":[]}";

  @Autowired private WebApplicationContext context;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private ExchangeCatalogVersionRepository versions;
  @Autowired private ExchangeCatalogPageRepository pages;

  private MockMvc mockMvc;
  private ExchangeSettings settings;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    settings = settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
    versions.deleteAll();
    versions.flush();
  }

  @Test
  void theGatewayInItsOwnNameReadsThePublicEntryPointAndPages() throws Exception {
    version(ExchangeCatalogDomain.MANUFACTURERS, ExchangeCatalogVariant.PUBLIC);

    mockMvc
        .perform(get(PATH).with(gateway()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.variant").value("PUBLIC"))
        .andExpect(jsonPath("$.version").value(1));
    mockMvc
        .perform(get(PATH + "/v/1/1").with(gateway()))
        .andExpect(status().isOk())
        .andExpect(content().string(PAGE_BODY));
  }

  @ParameterizedTest
  @MethodSource("publicDomains")
  void everyDomainIsServedOnItsOwnPath(@NotNull ExchangeCatalogDomain domain) throws Exception {
    version(domain, ExchangeCatalogVariant.PUBLIC);
    String path = ExchangePublicCatalogSnapshotController.PATH + "/" + domain.getSlug();

    mockMvc
        .perform(get(path).with(gateway()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.domain").value(domain.getSlug()))
        .andExpect(jsonPath("$.variant").value("PUBLIC"));
    mockMvc.perform(get(path + "/v/1/1").with(gateway())).andExpect(status().isOk());
  }

  @ParameterizedTest
  @MethodSource("publicDomains")
  void everyDomainRefusesAMemberToken(@NotNull ExchangeCatalogDomain domain) throws Exception {
    version(domain, ExchangeCatalogVariant.PUBLIC);
    String path = ExchangePublicCatalogSnapshotController.PATH + "/" + domain.getSlug();

    mockMvc.perform(get(path).with(member())).andExpect(status().isForbidden());
    mockMvc.perform(get(path + "/v/1/1").with(member())).andExpect(status().isForbidden());
  }

  @Test
  void theShopsAreMemberOnly() {
    assertThat(memberOnlyDomains()).containsExactly(ExchangeCatalogDomain.SHOPS);
  }

  @ParameterizedTest
  @MethodSource("memberOnlyDomains")
  void aMemberOnlyDomainHasNoPublicPath(@NotNull ExchangeCatalogDomain domain) throws Exception {
    version(domain, ExchangeCatalogVariant.MEMBER);
    String path = ExchangePublicCatalogSnapshotController.PATH + "/" + domain.getSlug();

    mockMvc.perform(get(path).with(gateway())).andExpect(status().isNotFound());
    mockMvc.perform(get(path + "/v/1/1").with(gateway())).andExpect(status().isNotFound());
  }

  @Test
  void theMemberVariantNeverReachesThePublicRoute() throws Exception {
    version(ExchangeCatalogDomain.MANUFACTURERS, ExchangeCatalogVariant.MEMBER);

    mockMvc
        .perform(get(PATH).with(gateway()))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CATALOG_NOT_READY"));
    mockMvc
        .perform(get(PATH + "/v/1/1").with(gateway()))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CATALOG_NOT_READY"));
  }

  @Test
  void aMemberTokenIsForbidden() throws Exception {
    version(ExchangeCatalogDomain.MANUFACTURERS, ExchangeCatalogVariant.PUBLIC);

    mockMvc.perform(get(PATH).with(member())).andExpect(status().isForbidden());
    mockMvc.perform(get(PATH + "/v/1/1").with(member())).andExpect(status().isForbidden());
  }

  @Test
  void theGatewayActingForAMemberIsForbidden() throws Exception {
    version(ExchangeCatalogDomain.MANUFACTURERS, ExchangeCatalogVariant.PUBLIC);

    mockMvc
        .perform(
            get(PATH)
                .with(gateway())
                .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, MEMBER)
                .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, "versekit-test")
                .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, "exchange.connect")
                .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, "k".repeat(43)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACTING_MEMBER_REFUSED"));
  }

  @Test
  void whileTheGlobalSwitchIsOffTheRouteAnswersExchangeDisabled() throws Exception {
    version(ExchangeCatalogDomain.MANUFACTURERS, ExchangeCatalogVariant.PUBLIC);
    settings.setEnabled(false);
    settingsRepository.saveAndFlush(settings);

    mockMvc
        .perform(get(PATH).with(gateway()))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("EXCHANGE_DISABLED"));
    mockMvc
        .perform(get(PATH + "/v/1/1").with(gateway()))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("EXCHANGE_DISABLED"));
  }

  private static @NotNull List<ExchangeCatalogDomain> publicDomains() {
    return Arrays.stream(ExchangeCatalogDomain.values())
        .filter(ExchangeCatalogDomain::isPublicVariant)
        .toList();
  }

  private static @NotNull List<ExchangeCatalogDomain> memberOnlyDomains() {
    return Arrays.stream(ExchangeCatalogDomain.values())
        .filter(domain -> !domain.isPublicVariant())
        .toList();
  }

  private void version(
      @NotNull ExchangeCatalogDomain domain, @NotNull ExchangeCatalogVariant variant) {
    ExchangeCatalogVersion version = new ExchangeCatalogVersion();
    version.setId(UUID.randomUUID());
    version.setDomain(domain);
    version.setVariant(variant);
    version.setVersion(1L);
    version.setContentDigest(new byte[32]);
    version.setEntry(
        "{\"domain\":\""
            + domain.getSlug()
            + "\",\"variant\":\""
            + variant.name()
            + "\","
            + "\"version\":1}");
    version.setRowCount(0);
    version.setPageCount(1);
    version.setMaxPageBytes(PAGE_BODY.length());
    version.setBuiltAt(Instant.now().minus(Duration.ofDays(1)));
    versions.saveAndFlush(version);
    byte[] body = PAGE_BODY.getBytes(StandardCharsets.UTF_8);
    pages.saveAllAndFlush(
        List.of(
            new ExchangeCatalogPage(
                new ExchangeCatalogPage.Key(version.getId(), 1), body, body.length, 0)));
  }

  private static @NotNull JwtRequestPostProcessor gateway() {
    return jwt()
        .jwt(token -> token.subject(GATEWAY).claim("azp", "test-ingest-gateway"))
        .authorities(new SimpleGrantedAuthority("ROLE_INGEST_GATEWAY"));
  }

  private static @NotNull JwtRequestPostProcessor member() {
    return jwt()
        .jwt(token -> token.subject(MEMBER))
        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"));
  }
}
