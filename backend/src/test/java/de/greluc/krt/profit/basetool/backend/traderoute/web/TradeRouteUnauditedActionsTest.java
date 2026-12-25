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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** What a member does with the route tool without leaving an audit row (REQ-TRADE-175). */
@SpringBootTest
@Transactional
class TradeRouteUnauditedActionsTest {

  private static final String ROOT = "/api/v1/trade-routes";
  private static final String MEMBER = "ROLE_KRT_MEMBER";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository users;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private AuditEventRepository auditEvents;

  private MockMvc mockMvc;
  private UUID member;
  private List<UUID> rowsBefore;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("unaudited-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
    member = users.saveAndFlush(user).getId();
    mockMvc
        .perform(
            json(
                put(ROOT + "/admin/settings"),
                "ROLE_ADMIN",
                "{\"enabled\":true,\"version\":%d}".formatted(StoredSwitch.version(mockMvc))))
        .andExpect(status().isOk());
    assertThat(auditEvents.findAll())
        .filteredOn(event -> member.equals(event.getActorUserId()))
        .extracting(AuditEvent::getEventType)
        .containsExactly(TradeRouteAuditEventType.TRADE_ROUTE_SETTINGS_CHANGED);
    rowsBefore = routeToolRows();
  }

  @Test
  void aSearchLeavesNoRow() throws Exception {
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Unaudited test hauler");
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal("96"));
    type.setIsQuantumCapable(true);
    String search =
        "{\"ships\":[{\"shipTypeId\":\"%s\"}]}".formatted(shipTypes.saveAndFlush(type).getId());

    String id =
        JsonPath.read(
            mockMvc
                .perform(json(post(ROOT + "/jobs/search"), MEMBER, search))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    await()
        .pollInSameThread()
        .untilAsserted(() ->
            mockMvc
                .perform(json(get(ROOT + "/jobs/" + id), MEMBER, ""))
                .andExpect(jsonPath("$.status").value("COMPLETED")));

    assertThat(routeToolRows()).containsExactlyInAnyOrderElementsOf(rowsBefore);
  }

  @Test
  void storingOwnStopOverheadsLeavesNoRow() throws Exception {
    mockMvc
        .perform(
            json(
                put(ROOT + "/stop-overheads"),
                MEMBER,
                "{\"version\":0,\"stopOverheads\":{\"city\":7},\"convoySurcharges\":{}}"))
        .andExpect(status().isOk());

    assertThat(routeToolRows()).containsExactlyInAnyOrderElementsOf(rowsBefore);
  }

  private List<UUID> routeToolRows() {
    return auditEvents.findAll().stream()
        .filter(event -> event.getDomain() == AuditDomain.TRADE_ROUTE)
        .map(AuditEvent::getId)
        .toList();
  }

  private MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String role, String body) {
    return request
        .with(
            jwt()
                .jwt(token -> token.subject(member.toString()))
                .authorities(new SimpleGrantedAuthority(role)))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }
}
