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

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Every signed-in member reads the map objects, nobody else (REQ-MAP-035). */
@SpringBootTest
class StarmapControllerTest {

  private static final String PLACE = "/api/v1/starmap/places/{id}";
  private static final String ITEMS = PLACE + "/shops/{shopId}/items";
  private static final String STOCK_PLACES = "/api/v1/starmap/matches/stock";
  private static final String COMMODITY = "/api/v1/starmap/matches/commodity";
  private static final String ITEM = "/api/v1/starmap/matches/item";

  @Autowired private WebApplicationContext context;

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
    mockMvc.perform(get(PLACE, UUID.randomUUID()).with(jwt())).andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACE + "/trade", UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACE + "/shops", UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(ITEMS, UUID.randomUUID(), UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get(PLACE + "/stock", UUID.randomUUID()).with(jwt()))
        .andExpect(status().isNotFound());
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
  @DisplayName("the 121st filter read within a minute is refused with Retry-After")
  void filterReadsHaveABudget() throws Exception {
    RequestPostProcessor member = jwt().jwt(token -> token.subject(UUID.randomUUID().toString()));
    for (int read = 0; read < 120; read++) {
      mockMvc
          .perform(get(STOCK_PLACES).param("block", "OWN").with(member))
          .andExpect(status().isOk());
    }

    mockMvc
        .perform(get(STOCK_PLACES).param("block", "OWN").with(member))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    mockMvc.perform(get("/api/v1/starmap").with(member)).andExpect(status().isOk());
  }

  @Test
  @DisplayName("nobody reads the starmap without signing in")
  void anAnonymousCallIsRefused() throws Exception {
    mockMvc.perform(get("/api/v1/starmap")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(PLACE, UUID.randomUUID())).andExpect(status().isUnauthorized());
    mockMvc.perform(get(PLACE + "/trade", UUID.randomUUID())).andExpect(status().isUnauthorized());
    mockMvc.perform(get(PLACE + "/shops", UUID.randomUUID())).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(ITEMS, UUID.randomUUID(), UUID.randomUUID()))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get(PLACE + "/stock", UUID.randomUUID())).andExpect(status().isUnauthorized());
    mockMvc.perform(get(STOCK_PLACES).param("block", "OWN")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(COMMODITY)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(ITEM)).andExpect(status().isUnauthorized());
  }
}
