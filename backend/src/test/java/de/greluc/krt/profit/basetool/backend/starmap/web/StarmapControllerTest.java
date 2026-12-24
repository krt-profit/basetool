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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Every signed-in member reads the map objects, nobody else (REQ-MAP-035). */
@SpringBootTest
class StarmapControllerTest {

  private static final String PLACE = "/api/v1/starmap/places/{id}";
  private static final String ITEMS = PLACE + "/shops/{shopId}/items";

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
  }
}
