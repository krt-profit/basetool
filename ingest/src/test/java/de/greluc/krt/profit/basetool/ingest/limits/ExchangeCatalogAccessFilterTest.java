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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeAnswerCode;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.LogCapture;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The catalogue access measuring (REQ-CATX-014): one count by outcome and one log line per
 * catalogue read, the bytes and transfers of a {@code 200}, the transfers of a {@code resolve},
 * labels that never name the member, and a log line that never shows the member's subject.
 */
class ExchangeCatalogAccessFilterTest {

  private static final String CLIENT = "versekit";
  private static final String SUB = "2b9f1c3e-0000-4000-8000-abcdefabcdef";
  private static final String ITEMS = "/exchange/v1/catalog/items";
  private static final String ITEMS_PAGE = ITEMS + "/v/7/2";
  private static final String RESOLVE = "/exchange/v1/catalog/resolve";

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final ExchangeCatalogAccessFilter filter = new ExchangeCatalogAccessFilter(registry);

  private static MockHttpServletRequest admitted(String method, String path) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    request.setAttribute(
        ExchangeRequestContext.ATTRIBUTE,
        new ExchangeRequestContext(
            CLIENT,
            SUB,
            "thumbprint",
            Set.of("exchange.catalog.items.read"),
            new ExchangeRegistry.Client(
                "VerseKit", true, Set.of(), null, null, null, null, null, null),
            null));
    return request;
  }

  private static void counted(MockHttpServletRequest request, long transfers) {
    request.setAttribute(
        ExchangeCatalogTransfers.COUNTED,
        new ExchangeCatalogTransfers.Counted(
            new ExchangeCatalogTransfers.Scope(
                CLIENT,
                SUB,
                ExchangeRoutes.CATALOG_DOMAIN_ITEMS,
                ExchangeRoutes.CATALOG_MEMBER_VARIANT),
            "counter",
            null,
            transfers));
  }

  private static FilterChain answering(int status, byte[] body) {
    return (_, response) -> {
      ((HttpServletResponse) response).setStatus(status);
      response.getOutputStream().write(body);
    };
  }

  private List<ILoggingEvent> run(MockHttpServletRequest request, FilterChain chain) {
    return LogCapture.capture(
        ExchangeCatalogAccessFilter.class,
        Level.INFO,
        () -> filter.doFilter(request, new MockHttpServletResponse(), chain));
  }

  private double requests(String client, String outcome) {
    return registry
        .get(MetricNames.EXCHANGE_CATALOG_REQUESTS)
        .tags(
            MetricNames.TAG_CLIENT_ID,
            client,
            MetricNames.TAG_DOMAIN,
            ExchangeRoutes.CATALOG_DOMAIN_ITEMS,
            MetricNames.TAG_VARIANT,
            ExchangeRoutes.CATALOG_MEMBER_VARIANT,
            MetricNames.TAG_OUTCOME,
            outcome)
        .counter()
        .count();
  }

  private double perDomain(String name) {
    Counter counter =
        registry
            .find(name)
            .tags(
                MetricNames.TAG_CLIENT_ID,
                CLIENT,
                MetricNames.TAG_DOMAIN,
                ExchangeRoutes.CATALOG_DOMAIN_ITEMS)
            .counter();
    return counter == null ? 0.0 : counter.count();
  }

  private static @NotNull Set<String> tagKeys(@NotNull Meter meter) {
    return meter.getId().getTags().stream().map(Tag::getKey).collect(Collectors.toSet());
  }

  @Test
  void everyCounterIsRegisteredAtZeroForEveryDomainAndOutcome() {
    for (String domain : ExchangeRoutes.CATALOG_DOMAINS) {
      for (ExchangeCatalogOutcome outcome : ExchangeCatalogOutcome.values()) {
        assertThat(
                registry
                    .get(MetricNames.EXCHANGE_CATALOG_REQUESTS)
                    .tags(
                        MetricNames.TAG_CLIENT_ID,
                        MetricNames.EXCHANGE_CLIENT_NONE,
                        MetricNames.TAG_DOMAIN,
                        domain,
                        MetricNames.TAG_OUTCOME,
                        outcome.getLabel())
                    .counter()
                    .count())
            .isZero();
      }
      for (String name :
          List.of(MetricNames.EXCHANGE_CATALOG_TRANSFERS, MetricNames.EXCHANGE_CATALOG_BYTES)) {
        assertThat(
                registry
                    .get(name)
                    .tags(
                        MetricNames.TAG_CLIENT_ID,
                        MetricNames.EXCHANGE_CLIENT_NONE,
                        MetricNames.TAG_DOMAIN,
                        domain)
                    .counter()
                    .count())
            .isZero();
      }
    }
  }

  @Test
  void aPageAnsweredOkCountsItsReadBytesAndTransferAndLogsOneLine() {
    MockHttpServletRequest request = admitted("GET", ITEMS_PAGE);
    counted(request, 1L);

    List<ILoggingEvent> events = run(request, answering(200, new byte[123]));

    assertThat(requests(CLIENT, "ok")).isEqualTo(1.0);
    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_BYTES)).isEqualTo(123.0);
    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_TRANSFERS)).isEqualTo(1.0);
    assertThat(events)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.INFO);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "catalog read domain=items variant=member version=7 page=2 status=200"
                      + " bytes=123");
        });
  }

  @Test
  void aBodyWrittenThroughTheWriterIsCountedInBytes() {
    MockHttpServletRequest request = admitted("GET", ITEMS);

    run(
        request,
        (_, response) -> {
          ((HttpServletResponse) response).setStatus(200);
          response.setCharacterEncoding(StandardCharsets.UTF_8.name());
          response.getWriter().write("\u00e4b");
        });

    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_BYTES)).isEqualTo(3.0);
  }

  @Test
  void aNotModifiedEntryCountsNoBytesAndLogsNoVersion() {
    List<ILoggingEvent> events = run(admitted("GET", ITEMS), answering(304, new byte[0]));

    assertThat(requests(CLIENT, "not_modified")).isEqualTo(1.0);
    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_BYTES)).isZero();
    assertThat(events)
        .singleElement()
        .extracting(ILoggingEvent::getFormattedMessage)
        .isEqualTo("catalog read domain=items variant=member version=- page=- status=304 bytes=0");
  }

  @Test
  void aRefusalCountsByItsNotedCodeAndNoTransfer() {
    MockHttpServletRequest request = admitted("GET", ITEMS_PAGE);
    counted(request, 1L);

    run(
        request,
        (servletRequest, response) -> {
          ExchangeAnswerCode.note((HttpServletRequest) servletRequest, "QUOTA_EXCEEDED");
          ((HttpServletResponse) response).setStatus(429);
        });

    assertThat(requests(CLIENT, "quota_exceeded")).isEqualTo(1.0);
    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_TRANSFERS)).isZero();
  }

  @Test
  void aChainThatThrowsCountsAsFailed() {
    MockHttpServletRequest request = admitted("GET", ITEMS_PAGE);

    assertThatThrownBy(() ->
            filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (_, _) -> {
                  throw new ServletException("boom");
                }))
        .isInstanceOf(ServletException.class);

    assertThat(requests(CLIENT, "failed")).isEqualTo(1.0);
  }

  @Test
  void aResolveAnsweredOkCountsItsTransfersButIsNoCatalogueRead() {
    MockHttpServletRequest request = admitted("POST", RESOLVE);
    counted(request, 2L);

    List<ILoggingEvent> events = run(request, answering(200, new byte[10]));

    assertThat(perDomain(MetricNames.EXCHANGE_CATALOG_TRANSFERS)).isEqualTo(2.0);
    assertThat(
            registry
                .find(MetricNames.EXCHANGE_CATALOG_REQUESTS)
                .tag(MetricNames.TAG_CLIENT_ID, CLIENT)
                .counters())
        .isEmpty();
    assertThat(events).isEmpty();
  }

  @Test
  void aRequestTheGateDidNotAdmitIsNotMeasured() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", ITEMS_PAGE);

    List<ILoggingEvent> events = run(request, answering(200, new byte[5]));

    assertThat(events).isEmpty();
    assertThat(
            registry
                .find(MetricNames.EXCHANGE_CATALOG_REQUESTS)
                .tag(MetricNames.TAG_CLIENT_ID, CLIENT)
                .counters())
        .isEmpty();
  }

  @Test
  void theCountersCarryExactlyTheirLabelsAndNeverTheMember() {
    MockHttpServletRequest request = admitted("GET", ITEMS_PAGE);
    counted(request, 1L);
    run(request, answering(200, new byte[1]));

    assertThat(registry.find(MetricNames.EXCHANGE_CATALOG_REQUESTS).meters())
        .isNotEmpty()
        .allSatisfy(meter ->
            assertThat(tagKeys(meter))
                .containsExactlyInAnyOrder(
                    MetricNames.TAG_CLIENT_ID,
                    MetricNames.TAG_DOMAIN,
                    MetricNames.TAG_VARIANT,
                    MetricNames.TAG_OUTCOME));
    for (String name :
        List.of(MetricNames.EXCHANGE_CATALOG_TRANSFERS, MetricNames.EXCHANGE_CATALOG_BYTES)) {
      assertThat(registry.find(name).meters())
          .isNotEmpty()
          .allSatisfy(meter ->
              assertThat(tagKeys(meter))
                  .containsExactlyInAnyOrder(MetricNames.TAG_CLIENT_ID, MetricNames.TAG_DOMAIN));
    }
    assertThat(registry.getMeters())
        .allSatisfy(meter ->
            assertThat(meter.getId().getTags()).extracting(Tag::getValue).doesNotContain(SUB));
  }

  @Test
  void theLogLineNeverShowsTheMembersSubject() {
    MockHttpServletRequest request = admitted("GET", ITEMS_PAGE);

    List<ILoggingEvent> events = run(request, answering(200, new byte[4]));

    assertThat(events)
        .isNotEmpty()
        .allSatisfy(event -> {
          assertThat(event.getFormattedMessage()).doesNotContain(SUB);
          assertThat(event.getMDCPropertyMap().values()).doesNotContain(SUB);
        });
  }
}
