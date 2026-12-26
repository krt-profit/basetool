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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The endpoints of the caller's own route jobs (REQ-TRADE-039, REQ-TRADE-041). */
@SpringBootTest
@Transactional
class RouteJobsControllerTest {

  private static final String PATH = "/api/v1/trade-routes/jobs";

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository users;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private SystemSettings settings;
  @Autowired private JobBudget budget;
  @Autowired private Clock clock;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;
  private UUID member;
  private UUID shipType;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    member = member();
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Route job test hauler");
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal("96"));
    type.setIsQuantumCapable(true);
    shipType = shipTypes.saveAndFlush(type).getId();
    settings.putSettingValue("traderoutes.enabled", "true");
  }

  @Test
  void aSearchIsAcceptedAsAJobItsMemberCanFollow_andIsNotAudited() throws Exception {
    String id =
        JsonPath.read(
            search(member, "{\"ships\":[{\"shipTypeId\":\"%s\"}]}".formatted(shipType))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.kind").value("SEARCH"))
                .andExpect(jsonPath("$.deadlineSeconds").value(60))
                .andExpect(jsonPath("$.request.ships[0].shipTypeId").value(shipType.toString()))
                .andExpect(jsonPath("$.ships[0].plannedScu").value(96))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");

    await()
        .pollInSameThread()
        .untilAsserted(() ->
            mockMvc
                .perform(get(PATH + "/" + id).with(as(member, "ROLE_KRT_MEMBER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.result.dataVersion").isNotEmpty())
                .andExpect(jsonPath("$.result.routes").isArray()));
    mockMvc
        .perform(post(PATH + "/" + id + "/stop").with(as(member, "ROLE_KRT_MEMBER")).with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"));
    mockMvc
        .perform(get(PATH + "/" + id).with(as(member(), "ROLE_KRT_MEMBER")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_JOB_EXPIRED"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE actor_user_id = ?", Long.class, member))
        .isZero();
  }

  @Test
  void aRequestThatBreaksItsRulesStartsNoJob() throws Exception {
    search(member, "{\"ships\":[]}").andExpect(status().isBadRequest());
    search(member, "{\"ships\":[{\"shipTypeId\":\"%s\"}],\"maxStops\":11}".formatted(shipType))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT"));
  }

  @Test
  void aNumberWithAHugeExponentIsRefusedUnread() throws Exception {
    search(
            member,
            "{\"ships\":[{\"shipTypeId\":\"%s\"}],\"offers\":{\"maxDanger\":1e-999999}}"
                .formatted(shipType))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"replan", "optimise", "candidates", "alternatives"})
  void anEditNamesWhatItWorksOn(String step) throws Exception {
    edit(step, "{}").andExpect(status().isBadRequest());
    edit(step, "{\"edit\":{\"stops\":[]}}").andExpect(status().isBadRequest());
    edit(
            step,
            "{\"edit\":{\"base\":{\"jobId\":\"%s\",\"routeIndex\":0}}}"
                .formatted(UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_JOB_EXPIRED"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"edit\":{\"base\":{}}}",
        "{\"edit\":{\"base\":%s,\"stops\":[{}]}}",
        "{\"edit\":{\"base\":%s,\"stops\":[null]}}",
        "{\"edit\":{\"base\":%s,\"marks\":[{}]}}",
        "{\"edit\":{\"base\":%s},\"mode\":\"ADD\",\"taken\":[{\"sellStop\":1,\"scu\":1}]}"
      })
  void anEditWithoutAnIdIsRefused(String body) throws Exception {
    String base = "{\"jobId\":\"%s\"}".formatted(UUID.randomUUID());

    edit("replan", body.replace("%s", base))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void takenAlternativesAndTheModeThatAddsThemGoTogether() throws Exception {
    String base = "\"edit\":{\"base\":{\"jobId\":\"%s\"}}".formatted(UUID.randomUUID());

    edit("replan", "{%s,\"mode\":\"ADD\"}".formatted(base)).andExpect(status().isBadRequest());
    edit(
            "replan",
            "{%s,\"taken\":[{\"commodityId\":\"%s\",\"buyStop\":0,\"sellStop\":1,\"scu\":1}]}"
                .formatted(base, UUID.randomUUID()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void theBudgetOfAMemberEndsWithARetryTime() throws Exception {
    String unknownShip = "{\"ships\":[{\"shipTypeId\":\"%s\"}]}".formatted(new UUID(0, 0));
    ResultActions answer;
    Instant minute;
    do {
      minute = thisMinute();
      spendTheBudget();
      answer = search(member, unknownShip);
    } while (!minute.equals(thisMinute()));

    answer
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_BUDGET_EXCEEDED"))
        .andExpect(header().exists("Retry-After"));
  }

  /** Names the clock minute, whose end gives every member a new budget. */
  private Instant thisMinute() {
    return clock.instant().truncatedTo(ChronoUnit.MINUTES);
  }

  private void spendTheBudget() {
    assertThatExceptionOfType(TradeRouteProblemException.class)
        .isThrownBy(() -> {
          while (true) {
            budget.spend(member);
          }
        });
  }

  @Test
  void onlyMembersReachTheEndpoints() throws Exception {
    String job = PATH + "/" + UUID.randomUUID();
    mockMvc.perform(get(job)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(job).with(as(member, "ROLE_BANK_EMPLOYEE")))
        .andExpect(status().isForbidden());
  }

  private ResultActions edit(String step, String body) throws Exception {
    return start(step, member, body);
  }

  private ResultActions search(UUID memberId, String body) throws Exception {
    return start("search", memberId, body);
  }

  private ResultActions start(String step, UUID memberId, String body) throws Exception {
    return mockMvc.perform(
        post(PATH + "/" + step)
            .with(as(memberId, "ROLE_KRT_MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private UUID member() {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("route-jobs-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
    return users.saveAndFlush(user).getId();
  }

  private static RequestPostProcessor as(UUID memberId, String role) {
    return jwt()
        .jwt(token -> token.subject(memberId.toString()))
        .authorities(new SimpleGrantedAuthority(role));
  }
}
