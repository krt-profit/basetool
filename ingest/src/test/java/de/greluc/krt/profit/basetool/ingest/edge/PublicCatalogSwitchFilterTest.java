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

package de.greluc.krt.profit.basetool.ingest.edge;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import de.greluc.krt.profit.basetool.ingest.support.TestLoggingProperties;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * The switch of the public catalogue (REQ-CATX-016): off by default, and while off every public
 * route answers {@code 404} with {@code Cache-Control: no-store} without reaching the chain.
 */
class PublicCatalogSwitchFilterTest {

  @Test
  void theSwitchIsOffUnlessConfigured() {
    ExchangePublicCatalogProperties properties =
        new Binder(new MapConfigurationPropertySource())
            .bindOrCreate("app.exchange.public-catalog", ExchangePublicCatalogProperties.class);

    assertThat(properties.enabled()).isFalse();
  }

  @Test
  void switchedOffEveryPublicRouteIsNotFoundAndNeverPassedOn() throws Exception {
    for (String route : PublicCatalogRoutes.ROUTES) {
      String path = route.replace("{version}", "1").replace("{page}", "1");
      MockFilterChain chain = new MockFilterChain();
      MockHttpServletResponse response = filter(false, path, chain);

      assertThat(response.getStatus()).as(path).isEqualTo(404);
      assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL))
          .isEqualTo(PublicCatalogSwitchFilter.NO_STORE);
      assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("\"NOT_FOUND\"");
      assertThat(chain.getRequest()).as("passed on").isNull();
    }
  }

  @Test
  void switchedOnAPublicRouteIsPassedOn() throws Exception {
    MockFilterChain chain = new MockFilterChain();
    MockHttpServletResponse response = filter(true, PublicCatalogRoutes.ITEMS + "/v/7/1", chain);

    assertThat(chain.getRequest()).isNotNull();
    assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isNull();
  }

  @Test
  void aRefusalNamesWhetherTheRouteIsOffOrThePathUnknown() throws Exception {
    MockHttpServletRequest off = new MockHttpServletRequest("GET", PublicCatalogRoutes.ITEMS);
    MockHttpServletRequest unknown =
        new MockHttpServletRequest("GET", "/catalog/v1/public/hangars");

    filter(false, off, new MockFilterChain());
    filter(true, unknown, new MockFilterChain());

    assertThat(PublicCatalogOutcome.of(off, 404)).isEqualTo(PublicCatalogOutcome.DISABLED);
    assertThat(PublicCatalogOutcome.of(unknown, 404)).isEqualTo(PublicCatalogOutcome.NOT_FOUND);
  }

  /**
   * Sends one {@code GET} through the filter.
   *
   * @param enabled the switch
   * @param path the request path
   * @param chain the chain behind the filter
   * @return the response
   * @throws Exception if the filter fails
   */
  private static MockHttpServletResponse filter(boolean enabled, String path, MockFilterChain chain)
      throws Exception {
    return filter(enabled, new MockHttpServletRequest("GET", path), chain);
  }

  /**
   * Sends a request through the filter.
   *
   * @param enabled the switch
   * @param request the request
   * @param chain the chain behind the filter
   * @return the response
   * @throws Exception if the filter fails
   */
  private static MockHttpServletResponse filter(
      boolean enabled, MockHttpServletRequest request, MockFilterChain chain) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    new PublicCatalogSwitchFilter(
            PublicCatalogTestProperties.of(enabled),
            JsonMapper.builder().build(),
            TestLoggingProperties.defaults())
        .doFilter(request, response, chain);
    return response;
  }
}
