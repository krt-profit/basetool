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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The loaner matrix through both gates, with the backend relay mocked (REQ-XCH-059): the matrix is
 * relayed as it is, the answer must match the matrix schema with its {@code maxItems}, and the
 * route needs {@code exchange.hangar.read}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeLoanerMatrixRouteTest {

  private static final String TOKEN = "loaner-matrix-token";
  private static final String PATH = "/exchange/v1/loaner-matrix";

  /** The most granting types either list of the published schema holds. */
  private static final int MAX_ENTRIES = 1000;

  private static final String ENTRY =
      """
      {"shipType":{"bt":"%s","name":"Kraken"},"loaners":[{"bt":"%s","name":"Polaris"}]}
      """;

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeRelay relay;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;

  private MockMvc mockMvc;
  private ECKey key;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                UUID.randomUUID().toString(),
                "exchange.connect exchange.hangar.read",
                Instant.now().minusSeconds(30)));
    grant(Set.of("exchange.connect", "exchange.hangar.read"));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
  }

  @Test
  void theMatrixIsRelayedAndPassesTheContract() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET), eq("/api/v1/exchange/loaner-matrix"), isNull(), any(), any()))
        .thenReturn(ok(matrix(1, 2)));

    call(PATH)
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loaners[0].name").value("Polaris"))
        .andExpect(jsonPath("$.possibleLoaners.length()").value(2));
  }

  @Test
  void anEmptyMatrixPassesTheContract() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any())).thenReturn(ok(matrix(0, 0)));

    call(PATH)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0))
        .andExpect(jsonPath("$.possibleLoaners.length()").value(0));
  }

  @Test
  void aListAboveTheSchemasMaximumBreaksTheContract() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok(matrix(1, MAX_ENTRIES + 1)));

    call(PATH)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aPairCarryingItsSourceBreaksTheContract() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(
            ok(matrix(1, 1).replace("\"loaners\":", "\"source\":\"ARTICLE\",\"loaners\":")));

    call(PATH)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void theMatrixNeedsTheHangarReadCapability() throws Exception {
    grant(Set.of("exchange.connect"));

    call(PATH)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  /**
   * Builds a matrix answer of the given sizes.
   *
   * @param items the granting types of {@code items}
   * @param possibleLoaners the granting types of {@code possibleLoaners}
   * @return the JSON
   */
  private static @NotNull String matrix(int items, int possibleLoaners) {
    return "{\"items\":"
        + entries(items)
        + ",\"possibleLoaners\":"
        + entries(possibleLoaners)
        + "}";
  }

  /**
   * Builds a list of granting types.
   *
   * @param count how many
   * @return the JSON array
   */
  private static @NotNull String entries(int count) {
    return IntStream.range(0, count)
        .mapToObj(_ -> ENTRY.strip().formatted(UUID.randomUUID(), UUID.randomUUID()))
        .collect(Collectors.joining(",", "[", "]"));
  }

  /**
   * Sets what the registry grants the client.
   *
   * @param capabilities the granted capabilities
   */
  private void grant(@NotNull Set<String> capabilities) {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(capabilities, "2.0.0", 120));
  }

  /**
   * Calls a route with a fresh DPoP proof.
   *
   * @param path the path and query
   * @return the result
   * @throws Exception if the request fails
   */
  private @NotNull ResultActions call(@NotNull String path) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, HttpMethod.GET, path, null, "VerseKit/2.1.0");
  }
}
