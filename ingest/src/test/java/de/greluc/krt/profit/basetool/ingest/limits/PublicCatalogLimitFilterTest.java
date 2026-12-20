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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import de.greluc.krt.profit.basetool.ingest.support.TestLoggingProperties;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * The public catalogue's in-memory limits (REQ-CATX-017): a network over its per-minute limit gets
 * {@code 429 RATE_LIMITED}, the route over its global budget {@code 503 PUBLIC_CATALOG_BUSY}, both
 * with {@code Retry-After} and {@code no-store}; one IPv6 {@code /64} shares one limit, and a
 * request refused per network spends nothing of the global budget.
 */
class PublicCatalogLimitFilterTest {

  private static final String ENTRY = "/catalog/v1/public/items";

  @Test
  void aNetworkOverItsLimitIsRateLimitedAndOthersAreNot() throws Exception {
    PublicCatalogLimitFilter filter = filter(2, 100);

    assertThat(send(filter, "203.0.113.7").getStatus()).isEqualTo(200);
    assertThat(send(filter, "203.0.113.7").getStatus()).isEqualTo(200);
    MockHttpServletRequest refused = request("203.0.113.7");
    MockHttpServletResponse response = send(filter, refused);

    assertThat(response.getStatus()).isEqualTo(429);
    assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("\"RATE_LIMITED\"");
    assertThat(Long.parseLong(response.getHeader(HttpHeaders.RETRY_AFTER))).isBetween(1L, 60L);
    assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    assertThat(PublicCatalogOutcome.of(refused, 429)).isEqualTo(PublicCatalogOutcome.RATE_LIMITED);
    assertThat(send(filter, "203.0.113.8").getStatus()).isEqualTo(200);
  }

  @Test
  void everyAddressOfOneIpv6Slash64SharesOneLimit() throws Exception {
    PublicCatalogLimitFilter filter = filter(2, 100);

    assertThat(send(filter, "2001:db8:1:2::1").getStatus()).isEqualTo(200);
    assertThat(send(filter, "2001:db8:1:2:ffff::9").getStatus()).isEqualTo(200);
    assertThat(send(filter, "2001:db8:1:2:abcd::3").getStatus()).isEqualTo(429);
    assertThat(send(filter, "2001:db8:1:3::1").getStatus()).isEqualTo(200);
  }

  @Test
  void theRouteOverItsGlobalBudgetIsBusy() throws Exception {
    PublicCatalogLimitFilter filter = filter(100, 2);

    assertThat(send(filter, "203.0.113.1").getStatus()).isEqualTo(200);
    assertThat(send(filter, "203.0.113.2").getStatus()).isEqualTo(200);
    MockHttpServletRequest refused = request("203.0.113.3");
    MockHttpServletResponse response = send(filter, refused);

    assertThat(response.getStatus()).isEqualTo(503);
    assertThat(response.getContentAsString(StandardCharsets.UTF_8))
        .contains("\"" + PublicCatalogLimitFilter.BUSY + "\"");
    assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("60");
    assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
    assertThat(PublicCatalogOutcome.of(refused, 503)).isEqualTo(PublicCatalogOutcome.BUSY);
  }

  @Test
  void aRequestRefusedPerNetworkSpendsNothingOfTheGlobalBudget() throws Exception {
    PublicCatalogLimitFilter filter = filter(1, 2);

    assertThat(send(filter, "203.0.113.7").getStatus()).isEqualTo(200);
    for (int i = 0; i < 5; i++) {
      assertThat(send(filter, "203.0.113.7").getStatus()).isEqualTo(429);
    }
    assertThat(send(filter, "203.0.113.8").getStatus()).isEqualTo(200);
  }

  /**
   * Builds a filter with the given limits.
   *
   * @param perIpPerMinute the per-network limit
   * @param globalPerMinute the global budget
   * @return the filter
   */
  private static PublicCatalogLimitFilter filter(int perIpPerMinute, int globalPerMinute) {
    return new PublicCatalogLimitFilter(
        PublicCatalogTestProperties.limits(perIpPerMinute, globalPerMinute, 50),
        JsonMapper.builder().build(),
        TestLoggingProperties.defaults());
  }

  /**
   * Builds a {@code GET} of an entry point from an address.
   *
   * @param remoteAddress the address
   * @return the request
   */
  private static MockHttpServletRequest request(String remoteAddress) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ENTRY);
    request.setRemoteAddr(remoteAddress);
    return request;
  }

  /**
   * Sends a {@code GET} from an address through the filter.
   *
   * @param filter the filter
   * @param remoteAddress the address
   * @return the response, {@code 200} when the request passed
   * @throws Exception if the filter fails
   */
  private static MockHttpServletResponse send(PublicCatalogLimitFilter filter, String remoteAddress)
      throws Exception {
    return send(filter, request(remoteAddress));
  }

  /**
   * Sends a request through the filter.
   *
   * @param filter the filter
   * @param request the request
   * @return the response, {@code 200} when the request passed
   * @throws Exception if the filter fails
   */
  private static MockHttpServletResponse send(
      PublicCatalogLimitFilter filter, MockHttpServletRequest request) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    return response;
  }
}
