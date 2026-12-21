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

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogMetrics;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.support.LogCapture;
import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The public catalogue's access log (REQ-CATX-017, REQ-OBS-027): one line per request with the
 * route kind, the domain, the status, the outcome and the network's day pseudonym, never the
 * address, the version or the query; and every request counted with its body bytes.
 */
class PublicCatalogAccessLogFilterTest {

  private static final String ADDRESS = "203.0.113.7";
  private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
  private static final byte[] BODY = "{\"version\":7}".getBytes(StandardCharsets.UTF_8);

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @Test
  void anEntryTransferIsLoggedWithThePseudonymAndCountedWithItsBytes() throws Exception {
    ExchangePublicCatalogProperties properties = PublicCatalogTestProperties.of(true);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog/v1/public/items");
    request.setQueryString("who=" + ADDRESS);
    request.setRemoteAddr(ADDRESS);

    List<ILoggingEvent> events =
        LogCapture.capture(
            PublicCatalogAccessLogFilter.class,
            Level.INFO,
            () -> filter(properties).doFilter(request, new MockHttpServletResponse(), ok()));

    String pseudonym =
        new PublicCatalogPseudonyms(properties).of(LocalDate.of(2026, 12, 20), ADDRESS);
    assertThat(events).hasSize(1);
    assertThat(events.getFirst().getFormattedMessage())
        .startsWith("Public catalogue entry items -> 200 ok p=" + pseudonym + " in ")
        .doesNotContain(ADDRESS)
        .doesNotContain("who=");
    assertThat(transfers("items")).isEqualTo(1.0);
    assertThat(bytes("items")).isEqualTo(BODY.length);
  }

  @Test
  void aPageIsLoggedWithoutItsVersion() throws Exception {
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/catalog/v1/public/manufacturers/v/31337/2");
    request.setRemoteAddr("2001:db8:1:2::1");

    List<ILoggingEvent> events =
        LogCapture.capture(
            PublicCatalogAccessLogFilter.class,
            Level.INFO,
            () ->
                filter(PublicCatalogTestProperties.of(true))
                    .doFilter(request, new MockHttpServletResponse(), ok()));

    assertThat(events.getFirst().getFormattedMessage())
        .startsWith("Public catalogue page manufacturers -> 200 ok p=")
        .doesNotContain("31337")
        .doesNotContain("2001");
    assertThat(transfers("manufacturers")).isZero();
    assertThat(bytes("manufacturers")).isEqualTo(BODY.length);
  }

  @Test
  void aMarkedRefusalIsLoggedAndCountedWithItsOutcome() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog/v1/public/items");
    request.setRemoteAddr(ADDRESS);
    FilterChain refusing =
        (req, res) -> {
          PublicCatalogOutcome.QUOTA_EXCEEDED.mark(req);
          ((HttpServletResponse) res).setStatus(429);
        };

    List<ILoggingEvent> events =
        LogCapture.capture(
            PublicCatalogAccessLogFilter.class,
            Level.INFO,
            () ->
                filter(PublicCatalogTestProperties.of(true))
                    .doFilter(request, new MockHttpServletResponse(), refusing));

    assertThat(events.getFirst().getFormattedMessage())
        .startsWith("Public catalogue entry items -> 429 quota_exceeded p=");
    assertThat(
            registry
                .get(MetricNames.CATALOG_PUBLIC_REQUESTS)
                .tags(MetricNames.TAG_DOMAIN, "items", MetricNames.TAG_OUTCOME, "quota_exceeded")
                .counter()
                .count())
        .isEqualTo(1.0);
    assertThat(transfers("items")).isZero();
  }

  @Test
  void aSwitchedOffRouteWithoutAKeyLogsNoPseudonym() throws Exception {
    ExchangePublicCatalogProperties off =
        new ExchangePublicCatalogProperties(false, null, 120, 1200, 50);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog/v1/public/items");
    request.setRemoteAddr(ADDRESS);
    FilterChain disabled =
        (req, res) -> {
          PublicCatalogOutcome.DISABLED.mark(req);
          ((HttpServletResponse) res).setStatus(404);
        };

    List<ILoggingEvent> events =
        LogCapture.capture(
            PublicCatalogAccessLogFilter.class,
            Level.INFO,
            () -> filter(off).doFilter(request, new MockHttpServletResponse(), disabled));

    assertThat(events.getFirst().getFormattedMessage())
        .startsWith("Public catalogue entry items -> 404 disabled p=- in ");
  }

  /**
   * Builds the filter on a fixed clock with its metrics in {@link #registry}.
   *
   * @param properties the route's properties
   * @return the filter
   */
  private PublicCatalogAccessLogFilter filter(ExchangePublicCatalogProperties properties) {
    PublicCatalogMetrics metrics = new PublicCatalogMetrics(registry, properties);
    metrics.register();
    return new PublicCatalogAccessLogFilter(
        new PublicCatalogPseudonyms(properties), metrics, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  /**
   * Returns a chain that answers {@code 200} with {@link #BODY} through the output stream.
   *
   * @return the chain
   */
  private static FilterChain ok() {
    return (req, res) -> {
      ((HttpServletResponse) res).setStatus(200);
      res.getOutputStream().write(BODY);
    };
  }

  /**
   * Reads the transfers of a domain.
   *
   * @param domain the domain
   * @return the count
   */
  private double transfers(String domain) {
    return registry
        .get(MetricNames.CATALOG_PUBLIC_TRANSFERS)
        .tags(MetricNames.TAG_DOMAIN, domain)
        .counter()
        .count();
  }

  /**
   * Reads the bytes of a domain.
   *
   * @param domain the domain
   * @return the count
   */
  private double bytes(String domain) {
    return registry
        .get(MetricNames.CATALOG_PUBLIC_BYTES)
        .tags(MetricNames.TAG_DOMAIN, domain)
        .counter()
        .count();
  }
}
