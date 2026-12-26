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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.handler;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.platform.internal.RequestLoggingFilter;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.SneakyThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Every signed-in member reads the map objects, nobody else (REQ-MAP-035). */
@SpringBootTest
class StarmapControllerTest {

  private static final String BY_ID = "?id={id}";
  private static final String PLACES = "/api/v1/starmap/places";
  private static final String ITEMS = PLACES + "/shops/items" + BY_ID + "&shopId={shopId}";
  private static final String STOCK_PLACES = "/api/v1/starmap/matches/stock";
  private static final String COMMODITY = "/api/v1/starmap/matches/commodity";
  private static final String ITEM = "/api/v1/starmap/matches/item";
  private static final String REDIRECT = "/api/v1/starmap/redirects" + BY_ID;

  @Autowired private WebApplicationContext context;

  /** Writes one line per request. */
  @Autowired private RequestLoggingFilter requestLog;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @DisplayName("a signed-in member without any role reads the starmap")
  void aMemberReadsTheStarmap() throws Exception {
    mockMvc
        .perform(get("/api/v1/starmap").with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.systems").isArray())
        .andExpect(jsonPath("$.connections").isArray());
  }

  @Test
  @DisplayName("an object that is nowhere on the starmap is not found")
  void anUnknownPlaceIsNotFound() throws Exception {
    mockMvc
        .perform(get(PLACES + BY_ID, UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACES + "/trade" + BY_ID, UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACES + "/shops" + BY_ID, UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(ITEMS, UUID.randomUUID(), UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACES + "/stock" + BY_ID, UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("an id that never was an object leads nowhere")
  void anUnknownIdLeadsNowhere() throws Exception {
    mockMvc.perform(get(REDIRECT, UUID.randomUUID()).with(jwt())).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("a read of stock places names whose stock it asks for")
  void aStockReadNamesItsBlock() throws Exception {
    mockMvc
        .perform(get(STOCK_PLACES).param("block", "OWN").with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sections").isEmpty())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    mockMvc.perform(get(STOCK_PLACES).with(jwt())).andExpect(status().isBadRequest());
    mockMvc
        .perform(get(STOCK_PLACES).param("block", "OTHERS").with(jwt()))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("a commodity or item the game does not have is not found")
  void anUnknownGoodIsNotFound() throws Exception {
    String id = UUID.randomUUID().toString();
    mockMvc
        .perform(get(COMMODITY).param("id", id).param("side", "BUY").with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(ITEM).param("id", id).with(jwt())).andExpect(status().isNotFound());
    mockMvc.perform(get(COMMODITY).param("id", id).with(jwt())).andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("after 120 filter reads in a row the budget runs out, with Retry-After")
  void filterReadsHaveABudget() throws Exception {
    RequestPostProcessor member = jwt().jwt(token -> token.subject(UUID.randomUUID().toString()));
    MockHttpServletRequestBuilder read = get(STOCK_PLACES).param("block", "OWN").with(member);
    for (int spent = 0; spent < 120; spent++) {
      mockMvc.perform(read).andExpect(status().isOk());
    }

    MockHttpServletResponse refused =
        IntStream.range(0, 120)
            .mapToObj(_ -> answer(read))
            .filter(response -> response.getStatus() != HttpStatus.OK.value())
            .findFirst()
            .orElseThrow();
    assertThat(refused.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(refused.getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
    mockMvc.perform(get("/api/v1/starmap").with(member)).andExpect(status().isOk());
  }

  @SneakyThrows
  private MockHttpServletResponse answer(MockHttpServletRequestBuilder request) {
    return mockMvc.perform(request).andReturn().getResponse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/v1/starmap/redirects",
        "/api/v1/starmap/places",
        "/api/v1/starmap/places/trade",
        "/api/v1/starmap/places/shops",
        "/api/v1/starmap/places/shops/items",
        "/api/v1/starmap/places/stock",
        "/api/v1/starmap/places/stock/UNIT_LAGER",
        COMMODITY,
        ITEM
      })
  @DisplayName("the log of a read names neither the place nor the good")
  void theLogNamesNeitherPlaceNorGood(String address) throws Exception {
    MockMvc logged =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilter(requestLog)
            .apply(springSecurity())
            .build();
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    Logger requests = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    Level level = requests.getLevel();
    requests.setLevel(Level.INFO);
    ListAppender<ILoggingEvent> lines = new ListAppender<>();
    lines.start();
    root.addAppender(lines);
    String place = UUID.randomUUID().toString();
    String shop = UUID.randomUUID().toString();
    try {
      logged
          .perform(
              get(address)
                  .queryParam("id", place)
                  .queryParam("shopId", shop)
                  .queryParam("side", "BUY")
                  .with(jwt()))
          .andExpect(handler().methodName(startsWith("get")))
          .andExpect(status().isNotFound());
    } finally {
      root.detachAppender(lines);
      requests.setLevel(level);
    }

    assertThat(lines.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .anyMatch(line -> line.contains("GET " + address + " "))
        .noneMatch(line -> line.contains(place))
        .noneMatch(line -> line.contains(shop));
  }

  @Test
  @DisplayName("nobody reads the starmap without signing in")
  void anAnonymousCallIsRefused() throws Exception {
    mockMvc.perform(get("/api/v1/starmap")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(PLACES + BY_ID, UUID.randomUUID())).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(PLACES + "/trade" + BY_ID, UUID.randomUUID()))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(PLACES + "/shops" + BY_ID, UUID.randomUUID()))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(ITEMS, UUID.randomUUID(), UUID.randomUUID()))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(PLACES + "/stock" + BY_ID, UUID.randomUUID()))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get(STOCK_PLACES).param("block", "OWN")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(COMMODITY)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(ITEM)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(REDIRECT, UUID.randomUUID())).andExpect(status().isUnauthorized());
  }
}
