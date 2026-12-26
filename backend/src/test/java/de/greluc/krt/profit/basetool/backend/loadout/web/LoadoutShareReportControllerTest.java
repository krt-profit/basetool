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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharableLoadout;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** Members report a share, administrators close the reports and end it (REQ-LOADOUT-041). */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutShareReportControllerTest {

  private static final String SHARED = "/api/v1/loadouts/shared";
  private static final String REPORTED = "/api/v1/loadouts/reported-shares";
  private static final String CLOSE = REPORTED + "/{id}/close";
  private static final String SHARE = REPORTED + "/{id}/share";
  private static final String TEXT = "Geheimer Satz";

  @Autowired private WebApplicationContext context;
  @Autowired private ShareCodes shareCodes;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private SharableLoadout loadout;
  private String code;
  private UUID reporter;
  private UUID admin;

  @BeforeEach
  void seed() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    loadout = SharableLoadout.of(context);
    HangarFixtures members = HangarFixtures.of(context).withTag("ReportWeb" + UUID.randomUUID());
    reporter = members.user("reporter").getId();
    admin = members.user("admin").getId();
    code =
        JsonPath.read(
            asOwner(put("/api/v1/loadouts/{id}/share", loadout.id()))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.code");
  }

  @Test
  void aSecondReport_isAConflict_inTheReportersLanguage() throws Exception {
    report("de").andExpect(status().isNoContent());

    report("de")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOADOUT_SHARE_ALREADY_REPORTED"))
        .andExpect(jsonPath("$.detail").value(containsString("schon gemeldet")));
    report("en").andExpect(jsonPath("$.detail").value(containsString("already reported")));
  }

  @Test
  void noAnswerToTheOwner_tellsOfAReport() throws Exception {
    List<String> before = ownersView();

    report("de").andExpect(status().isNoContent());

    assertThat(ownersView()).isEqualTo(before);
  }

  @Test
  void anAdministrator_seesOwnerAndNumberOnTheShare() throws Exception {
    report("de").andExpect(status().isNoContent());

    asAdmin(json(post(SHARED), "{\"code\":\"" + code + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.owner.memberId").value(loadout.owner().getId().toString()))
        .andExpect(jsonPath("$.owner.openReports").value(1));
  }

  @Test
  void closing_isAuditedOnce_leavesTheShare_andNamesNoReporter() throws Exception {
    report("de").andExpect(status().isNoContent());

    close("CONFIRMED", 1).andExpect(status().isNoContent());
    close("CONFIRMED", 1).andExpect(status().isNotFound());

    assertThat(shareCodes.codeOf(target())).isPresent();
    assertThat(audits("LOADOUT_REPORTS_CLOSED"))
        .singleElement()
        .satisfies(row -> {
          assertThat(row)
              .containsEntry("details", "kind=SHARE outcome=CONFIRMED reports=1")
              .containsEntry("target_user_id", loadout.owner().getId());
          assertThat(row.toString())
              .doesNotContain(reporter.toString())
              .doesNotContain(TEXT)
              .doesNotContain("Escort")
              .doesNotContain(code);
        });
  }

  @Test
  void closingWithAnotherNumberOfReports_isAConflict() throws Exception {
    report("de").andExpect(status().isNoContent());

    close("REJECTED", 2).andExpect(status().isConflict());
    close("REJECTED", 0).andExpect(status().isBadRequest());
  }

  @Test
  void endingTheShare_tellsTheOwnerOnce_andLeavesTheReportsOpen() throws Exception {
    report("de").andExpect(status().isNoContent());

    asAdmin(delete(SHARE, loadout.id())).andExpect(status().isNoContent());
    asAdmin(delete(SHARE, loadout.id())).andExpect(status().isNoContent());

    assertThat(shareCodes.codeOf(target())).isEmpty();
    assertThat(audits("LOADOUT_SHARE_ENDED"))
        .singleElement()
        .satisfies(row -> assertThat(row).containsEntry("details", "endedBy=ADMIN"));
    assertThat(
            events.stream(NoticeEvent.class)
                .filter(notice ->
                    notice.eventType() == NotificationEventType.LOADOUT_SHARE_ENDED_BY_ADMIN)
                .map(NoticeEvent::contextRecipientUserId))
        .containsExactly(loadout.owner().getId());
    asAdmin(get(REPORTED).param("size", "100"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.content[?(@.loadoutId == '%s')].shared".formatted(loadout.id()))
                .value(false));
    asAdmin(delete(SHARE, UUID.randomUUID())).andExpect(status().isNotFound());
  }

  @Test
  void onlyAnAdministrator_mayListCloseAndEnd() throws Exception {
    for (String role : List.of(Roles.KRT_MEMBER, Roles.LOGISTICIAN, Roles.MISSION_MANAGER)) {
      ask(get(REPORTED), reporter, role).andExpect(status().isForbidden());
      ask(delete(SHARE, loadout.id()), reporter, role).andExpect(status().isForbidden());
      ask(
              json(post(CLOSE, loadout.id()), "{\"outcome\":\"REJECTED\",\"openReports\":1}"),
              reporter,
              role)
          .andExpect(status().isForbidden());
    }
    asAdmin(get(REPORTED).param("size", "101")).andExpect(status().isBadRequest());
  }

  private List<String> ownersView() throws Exception {
    UUID ship =
        jdbc.queryForObject(
            "SELECT ship_id FROM ship_loadout WHERE id = ?", UUID.class, loadout.id());
    return List.of(
        body(asOwner(get("/api/v1/loadouts/ships/{id}", ship))),
        body(asOwner(json(post(SHARED), "{\"code\":\"" + code + "\"}"))));
  }

  private static String body(ResultActions answer) throws Exception {
    return answer.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  }

  private ShareTarget target() {
    return new ShareTarget(ShareKind.LOADOUT, loadout.id());
  }

  private List<Map<String, Object>> audits(String type) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT * FROM audit_event WHERE event_type = ? AND subject_id = ?", type, loadout.id());
  }

  private ResultActions report(String language) throws Exception {
    return ask(
        json(post(SHARED + "/reports"), "{\"code\":\"" + code + "\",\"text\":\"" + TEXT + "\"}")
            .header("Accept-Language", language),
        reporter,
        Roles.KRT_MEMBER);
  }

  private ResultActions close(String outcome, int openReports) throws Exception {
    return asAdmin(
        json(
            post(CLOSE, loadout.id()),
            "{\"outcome\":\"" + outcome + "\",\"openReports\":" + openReports + "}"));
  }

  private ResultActions asOwner(MockHttpServletRequestBuilder request) throws Exception {
    return ask(request, loadout.owner().getId(), Roles.KRT_MEMBER);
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
