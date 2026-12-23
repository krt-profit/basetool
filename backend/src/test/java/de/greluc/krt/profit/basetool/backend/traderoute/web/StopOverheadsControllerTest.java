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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The endpoints of the caller's own stop overheads (REQ-TRADE-014, REQ-TRADE-027). */
@SpringBootTest
@Transactional
class StopOverheadsControllerTest {

  private static final String PATH = "/api/v1/trade-routes/stop-overheads";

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
    user.setUsername("overheads-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
    member = users.saveAndFlush(user).getId();
    settings.putSettingValue("traderoutes.enabled", "true");
  }

  @Test
  void aMemberWithoutOwnValuesGetsTheDefaults() throws Exception {
    mockMvc
        .perform(get(PATH).with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(0))
        .andExpect(jsonPath("$.stopOverheads.city").doesNotExist())
        .andExpect(jsonPath("$.defaultStopOverheads.city").value(10))
        .andExpect(jsonPath("$.defaultConvoySurcharges.city").value(2));
  }

  @Test
  void aStoredValueComesBackWithTheNextVersion() throws Exception {
    store(0, "7").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

    mockMvc
        .perform(get(PATH).with(as("ROLE_KRT_MEMBER")))
        .andExpect(jsonPath("$.version").value(1))
        .andExpect(jsonPath("$.stopOverheads.city").value(7))
        .andExpect(jsonPath("$.stopOverheads.outpost").doesNotExist());
  }

  @Test
  void aStaleVersionIsAConflict() throws Exception {
    store(0, "7").andExpect(status().isOk());

    store(0, "8").andExpect(status().isConflict());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-1", "121"})
  void aValueOutsideTheRangeIsRefused(String minutes) throws Exception {
    store(0, minutes).andExpect(status().isBadRequest());
  }

  @Test
  void onlyMembersReachTheEndpoints() throws Exception {
    mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(PATH).with(as("ROLE_BANK_EMPLOYEE"))).andExpect(status().isForbidden());
  }

  private ResultActions store(long version, String cityMinutes) throws Exception {
    String body =
        "{\"version\":%d,\"stopOverheads\":{\"city\":%s},\"convoySurcharges\":{}}"
            .formatted(version, cityMinutes);
    return mockMvc.perform(
        put(PATH)
            .with(as("ROLE_KRT_MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private RequestPostProcessor as(String role) {
    return jwt()
        .jwt(token -> token.subject(member.toString()))
        .authorities(new SimpleGrantedAuthority(role));
  }
}
