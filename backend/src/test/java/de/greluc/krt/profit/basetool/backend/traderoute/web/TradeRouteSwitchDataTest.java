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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** What members stored outlives a time with the route tool switched off (REQ-TRADE-168). */
@SpringBootTest
@Transactional
class TradeRouteSwitchDataTest {

  private static final String TOOL = "/api/v1/trade-routes";
  private static final List<String> LISTS = List.of("/saved", "/shared", "/ratings/mine");

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    member =
        HangarFixtures.of(context).withTag("SwitchData" + UUID.randomUUID()).member("one").getId();
  }

  @Test
  void theRoutesAndReportsAreHiddenWhileTheToolIsOffAndThereAgainOnceItIsOn() throws Exception {
    switchTool(true);
    storeOneOfEach();
    Map<String, String> before = lists();
    assertThat(before.values())
        .allSatisfy(list -> assertThat(JsonPath.<Integer>read(list, "$.length()")).isOne());

    switchTool(false);
    for (String list : LISTS) {
      perform(get(TOOL + list), "", "KRT_MEMBER").andExpect(status().isNotFound());
    }

    switchTool(true);
    assertThat(lists()).isEqualTo(before);
  }

  private void storeOneOfEach() throws Exception {
    RouteBase source =
        JobsForSaving.ended(
            jobs, new JobOwner(member, RouteJobChannel.WEB), new RandomRoutes().route());
    String route =
        "{\"source\":{\"jobId\":\"%s\",\"routeIndex\":0},\"name\":\"Ore run\"}"
            .formatted(source.jobId());
    perform(post(TOOL + "/saved"), route, "KRT_MEMBER").andExpect(status().isCreated());
    perform(post(TOOL + "/shared"), route, "KRT_MEMBER").andExpect(status().isCreated());
    UUID terminal = UUID.randomUUID();
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, 'Trade desk')", terminal);
    jdbc.update(
        "INSERT INTO trade_route_stop_rating (id, user_id, scale, terminal_id, rating, reported_at,"
            + " report_day, origin) VALUES (?, ?, 'BUGS', ?, 4, now(), current_date, 'web')",
        UUID.randomUUID(),
        member,
        terminal);
  }

  private Map<String, String> lists() throws Exception {
    Map<String, String> read = new LinkedHashMap<>();
    for (String list : LISTS) {
      read.put(
          list,
          perform(get(TOOL + list), "", "KRT_MEMBER")
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString());
    }
    return read;
  }

  private void switchTool(boolean on) throws Exception {
    String settings = TOOL + "/admin/settings";
    int version =
        JsonPath.read(
            perform(get(settings), "", "ADMIN").andReturn().getResponse().getContentAsString(),
            "$.version");
    perform(put(settings), "{\"enabled\":%s,\"version\":%d}".formatted(on, version), "ADMIN")
        .andExpect(status().isOk());
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, String body, String role)
      throws Exception {
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(member.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_" + role)))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
