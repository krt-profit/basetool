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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ValuedLoadout;
import jakarta.persistence.EntityManager;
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

/** Members report a value of the calculator, administrators read and close it (REQ-LCALC-010). */
@SpringBootTest
@Transactional
class LoadoutValueReportControllerTest {

  private static final String REPORT = "/api/v1/loadouts/{id}/value-reports";
  private static final String REPORTED = "/api/v1/loadouts/reported-values";
  private static final String TEXT = "Geheimer Satz";

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private ValuedLoadout loadouts;
  private ValuedLoadout.Held reporter;
  private UUID admin;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    loadouts = ValuedLoadout.of(context);
    reporter = loadouts.held("reporter");
    admin = loadouts.hangar().user("admin").getId();
  }

  @Test
  void aCalculatedValueSentAlong_isIgnored() throws Exception {
    report("\"calculated\":999,").andExpect(status().isNoContent());

    asAdmin(reports())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].calculated").value(ValuedLoadout.ALPHA))
        .andExpect(jsonPath("$.content[0].shown").value(30.0))
        .andExpect(jsonPath("$.content[0].text").value(TEXT));
  }

  @Test
  void closing_isAudited_withoutReporterAndText() throws Exception {
    report("").andExpect(status().isNoContent());

    asAdmin(json(post(REPORTED + "/close"), closing(1))).andExpect(status().isNoContent());
    asAdmin(json(post(REPORTED + "/close"), closing(1))).andExpect(status().isNotFound());

    entityManager.flush();
    assertThat(
            jdbc.queryForList(
                "SELECT * FROM audit_event WHERE event_type = 'LOADOUT_REPORTS_CLOSED'"
                    + " AND subject_label = ?",
                loadouts.type().getName()))
        .singleElement()
        .satisfies(row -> {
          assertThat(row)
              .containsEntry("details", "kind=VALUE outcome=REJECTED reports=1 value=ALPHA");
          assertThat(row.toString())
              .doesNotContain(TEXT)
              .doesNotContain(reporter.member().getId().toString());
        });
  }

  @Test
  void onlyAnAdministrator_mayReadAndClose() throws Exception {
    report("").andExpect(status().isNoContent());

    for (String role : List.of(Roles.KRT_MEMBER, Roles.LOGISTICIAN, Roles.MISSION_MANAGER)) {
      UUID member = reporter.member().getId();
      ask(get(REPORTED), member, role).andExpect(status().isForbidden());
      ask(reports(), member, role).andExpect(status().isForbidden());
      ask(json(post(REPORTED + "/close"), closing(1)), member, role)
          .andExpect(status().isForbidden());
    }
    asAdmin(get(REPORTED).param("size", "101")).andExpect(status().isBadRequest());
    asAdmin(get(REPORTED).param("size", "100"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                    "$.content[?(@.reported.shipTypeId == '%s')].openReports"
                        .formatted(loadouts.type().getId()))
                .value(1));
  }

  private MockHttpServletRequestBuilder reports() {
    return get(REPORTED + "/reports")
        .param("shipTypeId", loadouts.type().getId().toString())
        .param("value", "ALPHA")
        .param("buildVersion", ValuedLoadout.BUILD)
        .param("formulaVersion", Integer.toString(ValuedLoadout.FORMULA_VERSION));
  }

  private String closing(int openReports) {
    return """
    {"reported": {"shipTypeId": "%s", "value": "ALPHA", "buildVersion": "%s",
     "formulaVersion": %d}, "outcome": "REJECTED", "openReports": %d}
    """
        .formatted(
            loadouts.type().getId(),
            ValuedLoadout.BUILD,
            ValuedLoadout.FORMULA_VERSION,
            openReports);
  }

  private ResultActions report(String extra) throws Exception {
    return ask(
        json(
            post(REPORT, reporter.id()),
            "{%s\"value\":\"ALPHA\",\"shown\":30,\"text\":\"%s\",\"entries\":[],\"assignments\":[]}"
                .formatted(extra, TEXT)),
        reporter.member().getId(),
        Roles.KRT_MEMBER);
  }

  private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
    return ask(request, admin, Roles.ADMIN);
  }

  private ResultActions ask(MockHttpServletRequestBuilder request, UUID member, String role)
      throws Exception {
    return mockMvc.perform(
        request.with(
            jwt()
                .jwt(token -> token.subject(member.toString()))
                .authorities(new SimpleGrantedAuthority(Roles.authority(role)))));
  }

  private static MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }
}
