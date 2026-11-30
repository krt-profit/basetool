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

package de.greluc.krt.profit.basetool.backend.controller;

import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevision;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.web.AdminLoanerMatrixController;
import java.time.Instant;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * {@link AdminLoanerMatrixController} and the pair routes are admin-only, list the kept revisions
 * without their raw bodies and answer the waiting revision, its release past the threshold, the
 * rollback and the pair overrides (REQ-HANGAR-026, REQ-HANGAR-031, REQ-HANGAR-033,
 * REQ-HANGAR-038…040).
 */
@SpringBootTest
class AdminLoanerMatrixControllerTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";
  private static final String RAW_BODY = "<table><tr><td>raw-body-marker</td></tr></table>";

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixRevisionRepository revisions;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_matrix_revision");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @AfterEach
  void tearDown() {
    jdbc.update("DELETE FROM loaner_matrix_revision");
  }

  @Test
  void anOfficerCanNeitherReadTheRevisionsNorReadTheArticle() throws Exception {
    mockMvc
        .perform(get(BASE).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/read")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            get(BASE + "/waiting")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/revisions/{id}/apply", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void anOfficerCanNeitherRollBackNorReadOrSetThePairs() throws Exception {
    mockMvc
        .perform(
            get(BASE + "/revisions/{id}/impact", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(BASE + "/revisions/{id}/rollback", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            get(BASE + "/pairs")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(BASE + "/pairs")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OFFICER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipTypeId\":\""
                        + UUID.randomUUID()
                        + "\",\"loanerTypeId\":\""
                        + UUID.randomUUID()
                        + "\",\"setting\":\"GRANT\",\"version\":null}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void anUnknownRevisionCannotBeRolledBackTo_andAPairNeedsItsTypesAndSetting() throws Exception {
    mockMvc
        .perform(
            post(BASE + "/revisions/{id}/rollback", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            put(BASE + "/pairs")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shipTypeId\":\"" + UUID.randomUUID() + "\",\"version\":null}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void withoutAWaitingRevisionTheBannerReadsNothing_andNothingCanBeAppliedByHand()
      throws Exception {
    mockMvc
        .perform(
            get(BASE + "/waiting")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(
            post(BASE + "/revisions/{id}/apply", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isConflict());
  }

  @Test
  void anAdminReadsTheRevisionsWithoutTheirRawBodies() throws Exception {
    LoanerMatrixRevision revision = new LoanerMatrixRevision();
    Instant read = Instant.parse("2026-11-13T06:00:00Z");
    revision.setFirstReadAt(read);
    revision.setLastReadAt(read);
    revision.setArticleUpdatedAt(Instant.parse("2026-11-12T17:18:59Z"));
    revision.setStamp("Last Updated: November 12th, 2026 | 4.10.3-live.13165946");
    revision.setContentHash("a".repeat(64));
    revision.setRawBody(RAW_BODY);
    revision.setRowCount(52);
    revisions.save(revision);

    mockMvc
        .perform(
            get(BASE)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revisionCount").value(1))
        .andExpect(jsonPath("$.revisions[0].revision.rowCount").value(52))
        .andExpect(
            jsonPath("$.revisions[0].revision.stamp")
                .value("Last Updated: November 12th, 2026 | 4.10.3-live.13165946"))
        .andExpect(content().string(not(Matchers.containsString("raw-body-marker"))));
  }
}
