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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
  @Autowired private JdbcTemplate jdbc;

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

  @Test
  void detailsRecheckOwnershipVisibilityAndTheFeatureSwitch() throws Exception {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Ship choices " + UUID.randomUUID());
    ShipType type =
        hangar.shipType(
            "Hauler",
            true,
            candidate -> {
              candidate.setVehicleKind(ShipVehicleKind.SPACESHIP);
              candidate.setScu(BigDecimal.TEN);
              candidate.setIsQuantumCapable(true);
            });
    UUID own =
        hangar.ship(users.findById(member).orElseThrow(), type, HangarFixtures.LOANER).getId();
    UUID foreign = hangar.ship(hangar.user("other"), type).getId();
    String path = PATH + "/ships/" + own;
    mockMvc
        .perform(get(PATH + "/ships?summary=true").with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.own[0].id").value(own.toString()));
    mockMvc
        .perform(get(path).with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outfit.scu").value(10))
        .andExpect(jsonPath("$.loadoutSummary").doesNotExist());
    mockMvc
        .perform(get(PATH + "/ships/" + foreign).with(as("ROLE_ADMIN")))
        .andExpect(status().isNotFound());
    settings.putSettingValue("traderoutes.enabled", "false");
    mockMvc.perform(get(path).with(as("ROLE_KRT_MEMBER"))).andExpect(status().isNotFound());
    settings.putSettingValue("traderoutes.enabled", "true");
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?, now())",
        member,
        type.getId());
    mockMvc.perform(get(path).with(as("ROLE_KRT_MEMBER"))).andExpect(status().isNotFound());
    mockMvc
        .perform(get(PATH + "/ships?summary=true").with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.own").isEmpty());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "/ships",
        "/ships?summary=true",
        "/ships/57a70000-0000-4000-8000-000000000001"
      })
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
