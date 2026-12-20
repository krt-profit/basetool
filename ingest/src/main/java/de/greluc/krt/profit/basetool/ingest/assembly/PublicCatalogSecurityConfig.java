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

package de.greluc.krt.profit.basetool.ingest.assembly;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogAccessLogFilter;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogPseudonyms;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogSwitchFilter;
import de.greluc.krt.profit.basetool.ingest.limits.PublicCatalogLimitFilter;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogMetrics;
import java.time.Clock;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * The anonymous filter chain of the public catalogue, {@code /catalog/**} (REQ-CATX-016, ADR-0467).
 *
 * <p>Ordered after the management and scrape chains and before {@link SecurityConfig}, it reads no
 * credential at all: no resource server, so an {@code Authorization} or {@code DPoP} header is
 * ignored and never answered with {@code 401}. It is stateless, has no CSRF and no CORS, and sends
 * the main chain's security headers. Before authorization runs, {@link
 * PublicCatalogAccessLogFilter} logs and counts every request, {@link PublicCatalogSwitchFilter}
 * refuses every request the switch or the route table does not admit, and {@link
 * PublicCatalogLimitFilter} applies the per-network and global limits (REQ-CATX-017).
 */
@Configuration
public class PublicCatalogSecurityConfig {

  /**
   * Builds the public catalogue's chain.
   *
   * @param http the Spring Security builder for this chain
   * @param properties the public catalogue's switch
   * @param objectMapper writes the switch filter's problem body
   * @param loggingProperties names the correlation id the problem carries
   * @param pseudonyms computes the network pseudonym the access log carries
   * @param metrics counts every request of the route
   * @return the configured chain
   * @throws Exception propagated from {@link HttpSecurity#build()}
   */
  @Bean
  @Order(2)
  public SecurityFilterChain publicCatalogFilterChain(
      @NotNull HttpSecurity http,
      @NotNull ExchangePublicCatalogProperties properties,
      @NotNull ObjectMapper objectMapper,
      @NotNull LoggingProperties loggingProperties,
      @NotNull PublicCatalogPseudonyms pseudonyms,
      @NotNull PublicCatalogMetrics metrics)
      throws Exception {
    http.securityMatcher(PublicCatalogRoutes.SURFACE)
        .csrf(AbstractHttpConfigurer::disable)
        .cors(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .headers(SecurityConfig::securityHeaders)
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .addFilterBefore(
            new PublicCatalogAccessLogFilter(pseudonyms, metrics, Clock.systemUTC()),
            AuthorizationFilter.class)
        .addFilterBefore(
            new PublicCatalogSwitchFilter(properties, objectMapper, loggingProperties),
            AuthorizationFilter.class)
        .addFilterBefore(
            new PublicCatalogLimitFilter(properties, objectMapper, loggingProperties),
            AuthorizationFilter.class);
    return http.build();
  }
}
