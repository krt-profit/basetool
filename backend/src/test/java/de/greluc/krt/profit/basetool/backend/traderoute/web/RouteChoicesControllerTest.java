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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The endpoints that fill the route request form (REQ-TRADE-073). */
@SpringBootTest
@Transactional
class RouteChoicesControllerTest {

  private static final String PATH = "/api/v1/trade-routes/choices";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository users;
  @Autowired private SystemSettings settings;

  private MockMvc mockMvc;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("choices-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
    member = users.saveAndFlush(user).getId();
    settings.putSettingValue("traderoutes.enabled", "true");
  }

  @Test
  void aMemberReadsTheChoicesAndTheShips() throws Exception {
    mockMvc
        .perform(get(PATH).with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dataVersion").isString())
        .andExpect(jsonPath("$.limits.savedRoutes").value(50))
        .andExpect(jsonPath("$.terminals").isArray());
    mockMvc
        .perform(get(PATH + "/ships").with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.own").isEmpty())
        .andExpect(jsonPath("$.types").isArray());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/ships"})
  void onlyMembersReachTheEndpoints(String path) throws Exception {
    mockMvc.perform(get(PATH + path)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(PATH + path).with(as("ROLE_BANK_EMPLOYEE")))
        .andExpect(status().isForbidden());
  }

  private RequestPostProcessor as(String role) {
    return jwt()
        .jwt(token -> token.subject(member.toString()))
        .authorities(new SimpleGrantedAuthority(role));
  }
}
