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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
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

/** The endpoints for the ratings of stops (REQ-TRADE-115 to REQ-TRADE-120, REQ-TRADE-166). */
@SpringBootTest
@Transactional
class StopRatingsControllerTest {

  private static final String PATH = "/api/v1/trade-routes/ratings";

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private JdbcTemplate jdbc;

  private final UUID terminal = UUID.randomUUID();
  private MockMvc mockMvc;
  private UUID member;
  private UUID other;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures accounts = HangarFixtures.of(context).withTag("StopRatings" + UUID.randomUUID());
    member = accounts.member("one").getId();
    other = accounts.member("two").getId();
    settings.putSettingValue("traderoutes.enabled", "true");
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, 'Trade desk')", terminal);
  }

  @Test
  void aReportMustFitItsScale() throws Exception {
    String bugs = "\"scale\":\"BUGS\",\"terminalId\":\"" + terminal + "\"";
    for (String body :
        List.of(
            "{\"object\":{" + bugs + "},\"value\":0}",
            "{\"object\":{" + bugs + "},\"value\":6}",
            "{\"object\":{" + bugs + "}}",
            "{\"value\":3}",
            "{\"object\":{\"scale\":\"BUGS\"},\"value\":3}",
            "{\"object\":{" + bugs + ",\"placeId\":\"" + terminal + "\"},\"value\":3}",
            "{\"object\":{" + bugs + ",\"side\":\"SALE\"},\"value\":3}",
            "{\"object\":{\"scale\":\"DANGER\",\"terminalId\":\"" + terminal + "\"},\"value\":3}",
            "{\"object\":{\"scale\":\"AVAILABILITY\",\"terminalId\":\""
                + terminal
                + "\"},\"value\":50}")) {
      perform(post(PATH), body, member, "KRT_MEMBER").andExpect(status().isBadRequest());
    }
  }

  @Test
  void aMemberReadsAndDeletesOnlyTheirOwnReportsAndNobodyIsNamed() throws Exception {
    UUID report = reportOf(member);

    String own =
        perform(get(PATH + "/mine"), "", member, "KRT_MEMBER")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(report.toString()))
            .andExpect(jsonPath("$[0].objectName").value("Trade desk"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(own).doesNotContain(member.toString(), "origin");
    perform(get(PATH + "/mine"), "", other, "KRT_MEMBER")
        .andExpect(jsonPath("$.length()").value(0));
    perform(delete(PATH + "/mine/" + report), "", other, "KRT_MEMBER")
        .andExpect(status().isNotFound());

    perform(delete(PATH + "/mine/" + report), "", member, "KRT_MEMBER")
        .andExpect(status().isNoContent());

    perform(get(PATH + "/mine"), "", member, "KRT_MEMBER")
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void onlyAnAdminResets() throws Exception {
    reportOf(member);
    String object = "{\"scale\":\"BUGS\",\"terminalId\":\"" + terminal + "\"}";

    perform(post(PATH + "/reset"), object, other, "KRT_MEMBER").andExpect(status().isForbidden());
    perform(post(PATH + "/reset"), "{\"scale\":\"BUGS\"}", other, "ADMIN")
        .andExpect(status().isBadRequest());
    perform(post(PATH + "/reset"), object, other, "ADMIN")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.removed").value(nullValue()));
  }

  @Test
  void nothingAnswersWhileTheToolIsOff() throws Exception {
    settings.putSettingValue("traderoutes.enabled", "false");

    perform(get(PATH), "", member, "KRT_MEMBER").andExpect(status().isNotFound());
    perform(get(PATH + "/mine"), "", member, "KRT_MEMBER").andExpect(status().isNotFound());
  }

  @Test
  void aReportIsThereAgainOnceTheToolIsBackOn() throws Exception {
    UUID report = reportOf(member);

    settings.putSettingValue("traderoutes.enabled", "false");
    perform(get(PATH + "/mine"), "", member, "KRT_MEMBER").andExpect(status().isNotFound());
    settings.putSettingValue("traderoutes.enabled", "true");

    perform(get(PATH + "/mine"), "", member, "KRT_MEMBER")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(report.toString()));
  }

  private UUID reportOf(UUID reporter) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO trade_route_stop_rating (id, user_id, scale, terminal_id, rating, reported_at,"
            + " report_day, origin) VALUES (?, ?, 'BUGS', ?, 4, now(), current_date, 'web')",
        id,
        reporter,
        terminal);
    return id;
  }

  private ResultActions perform(
      MockHttpServletRequestBuilder request, String body, UUID caller, String role)
      throws Exception {
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_" + role)))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
