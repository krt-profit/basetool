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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeLimitProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.JsonNode;

/**
 * Counting a {@code resolve} against the daily transfer cap of the catalogue domain its {@code
 * kind} resolves, one transfer per started block of references (REQ-CATX-014).
 */
@ExtendWith(MockitoExtension.class)
class ExchangeResolveTransfersTest {

  private static final int REFS_PER_TRANSFER = 500;
  private static final int TRANSFERS_PER_DAY = 10;

  @Mock private ExchangeCatalogTransfers transfers;
  @Mock private ExchangeRefusals refusals;
  @Mock private ExchangeRelayResponses responses;

  @ParameterizedTest
  @CsvSource({"ITEM, items", "BLUEPRINT, blueprints", "MATERIAL, commodities", "SHIP_TYPE, ships"})
  void aResolveCountsAgainstTheDomainItsKindResolves(String kind, String domain) {
    when(transfers.admitResolve(any(), any(), anyLong(), anyInt()))
        .thenReturn(ExchangeCatalogTransfers.Admission.COUNTED);
    MockHttpServletRequest request = request();

    assertThat(resolveTransfers().admit(body(kind, REFS_PER_TRANSFER + 1), request)).isNull();

    ArgumentCaptor<ExchangeCatalogTransfers.Scope> scope =
        ArgumentCaptor.forClass(ExchangeCatalogTransfers.Scope.class);
    verify(transfers).admitResolve(eq(request), scope.capture(), eq(2L), eq(TRANSFERS_PER_DAY));
    assertThat(scope.getValue().domain()).isEqualTo(domain);
    assertThat(scope.getValue().variant()).isEqualTo(ExchangeRoutes.CATALOG_MEMBER_VARIANT);
  }

  @Test
  void everyResolveKindCountsAgainstACatalogueDomainTheGatewayServes() {
    assertThat(ExchangeRoutes.RESOLVE_KIND_DOMAINS.keySet())
        .isEqualTo(ExchangeRoutes.RESOLVE_KIND_SCOPES.keySet());
    assertThat(ExchangeRoutes.CATALOG_DOMAINS)
        .containsAll(ExchangeRoutes.RESOLVE_KIND_DOMAINS.values());
    ExchangeRoutes.RESOLVE_KIND_DOMAINS.forEach((kind, domain) ->
        assertThat(ExchangeRoutes.RESOLVE_KIND_SCOPES.get(kind))
            .as(kind)
            .isEqualTo("exchange.catalog." + domain + ".read"));
  }

  @Test
  void aResolveOfAnUnknownKindIsNotCounted() {
    assertThat(resolveTransfers().admit(body("PAINT", 1), request())).isNull();

    verifyNoInteractions(transfers, refusals, responses);
  }

  /**
   * Builds the step under test on the default limits.
   *
   * @return the step
   */
  private @NotNull ExchangeResolveTransfers resolveTransfers() {
    return new ExchangeResolveTransfers(
        transfers,
        new ExchangeLimitProperties(
            120,
            1200,
            500,
            10,
            50000,
            600,
            100000,
            60,
            600,
            TRANSFERS_PER_DAY,
            REFS_PER_TRANSFER,
            300),
        refusals,
        responses);
  }

  /**
   * Builds a request the gate admitted for the test client.
   *
   * @return the request
   */
  private static @NotNull MockHttpServletRequest request() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(
        ExchangeRequestContext.ATTRIBUTE,
        new ExchangeRequestContext(
            ExchangeTestSupport.CLIENT,
            "member",
            "thumbprint",
            Set.of(),
            new ExchangeRegistry.Client(
                "VerseKit", true, Set.of(), null, null, null, null, null, null),
            null));
    return request;
  }

  /**
   * Builds a resolve request body of one kind with the given number of references.
   *
   * @param kind the {@code kind}
   * @param refs how many references it names
   * @return the parsed body
   */
  private static @NotNull JsonNode body(@NotNull String kind, int refs) {
    StringBuilder json = new StringBuilder("{\"kind\":\"").append(kind).append("\",\"refs\":[");
    for (int i = 0; i < refs; i++) {
      json.append(i == 0 ? "" : ",").append("{\"name\":\"r").append(i).append("\"}");
    }
    return ExchangeTestSupport.MAPPER.readTree(json.append("]}").toString());
  }
}
