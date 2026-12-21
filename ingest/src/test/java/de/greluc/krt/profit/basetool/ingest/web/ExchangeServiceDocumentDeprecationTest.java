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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeGatewayProperties;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeScopeTransitionProperties;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.JsonNode;

/**
 * The service document's {@code deprecations} on either side of the catalogue scope transition's
 * end (REQ-CATX-028).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeServiceDocumentDeprecationTest {

  private static final Instant ENDED = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant RUNNING = Instant.parse("2099-01-01T00:00:00Z");
  private static final String DOCS = "https://krt-profit.github.io/basetool/";
  private static final String SCHEMA = "service-document.schema.json";

  private final ExchangeRequestContext context =
      new ExchangeRequestContext(
          ExchangeTestSupport.CLIENT,
          "member",
          "thumbprint",
          Set.of("exchange.connect"),
          new ExchangeRegistry.Client(
              "VerseKit", true, Set.of("exchange.connect"), null, null, null, null, null, null),
          null);
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  @Mock private ExchangeRelay relay;
  @Mock private ExchangeAnswers answers;
  @Mock private ExchangeRelayResponses responses;
  @Mock private ExchangeResolveTransfers resolveTransfers;
  @Mock private ExchangeCatalogScopes catalogScopes;

  @Test
  void theServiceDocumentAnnouncesTheTransitionWithItsEndWhileItRuns() {
    JsonNode deprecations = deprecations(RUNNING);

    assertThat(deprecations.size()).isEqualTo(1);
    assertThat(deprecations.get(0).get("feature").stringValue())
        .isEqualTo(ExchangeController.SCOPE_TRANSITION_FEATURE);
    assertThat(deprecations.get(0).get("sunset").stringValue()).isEqualTo(RUNNING.toString());
    assertThat(deprecations.get(0).get("link").stringValue())
        .isEqualTo(DOCS + "resources/catalog#scopes");
  }

  @Test
  void theServiceDocumentAnnouncesNoDeprecationOnceTheTransitionEnded() {
    assertThat(deprecations(ENDED).isEmpty()).isTrue();
  }

  /**
   * Answers the service document of an admitted request whose installation lookup failed, on a
   * transition that ends at the given instant, and returns its {@code deprecations}.
   *
   * @param end the end of the transition, read on the system clock
   * @return the document's {@code deprecations} array
   */
  private @NotNull JsonNode deprecations(@NotNull Instant end) {
    request.setAttribute(ExchangeRequestContext.ATTRIBUTE, context);
    when(relay.forward(
            eq(HttpMethod.GET),
            eq(ExchangeController.BACKEND + "/me/installation"),
            isNull(),
            eq(context),
            isNull()))
        .thenReturn(ExchangeRelay.Result.failed());
    ExchangeController controller =
        new ExchangeController(
            relay,
            new ExchangeGatewayProperties("exchange:registry", Duration.ofSeconds(5), DOCS),
            ExchangeTestSupport.MAPPER,
            answers,
            responses,
            resolveTransfers,
            catalogScopes,
            new CatalogScopeTransition(
                new ExchangeScopeTransitionProperties(end), new SimpleMeterRegistry()));
    when(answers.passes(any(), eq(SCHEMA), eq(request))).thenReturn(true);

    ResponseEntity<?> response = controller.serviceDocument(request, null);

    assertThat(response.getBody()).isInstanceOf(JsonNode.class);
    return ((JsonNode) response.getBody()).get("deprecations");
  }
}
