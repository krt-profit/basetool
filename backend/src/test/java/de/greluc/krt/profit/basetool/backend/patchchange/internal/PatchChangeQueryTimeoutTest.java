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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * A patch change whose lock wait the general query timeout ends records nothing and asks the
 * administrator to try again (REQ-PATCH-005, REQ-DATA-009).
 *
 * <p>Shares its context with {@code QueryTimeoutConfigTest} through the same two properties.
 */
@SpringBootTest
@TestPropertySource(
    properties = {
      "spring.jpa.properties.jakarta.persistence.query.timeout=3000",
      "app.database.lock.timeout=1000"
    })
class PatchChangeQueryTimeoutTest {

  private static final String LABEL = "0.1";

  @Autowired private WebApplicationContext context;
  @Autowired private PatchChangeRepository patchChanges;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void aTriggerWhoseLockWaitTimesOut_isRefusedAsBusy_andRecordsNothing() throws Exception {
    User admin =
        HangarFixtures.of(context)
            .withTag("Timeout" + UUID.randomUUID())
            .withCommitted(committed)
            .user("admin");

    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<Integer> other = race.hold(null, patchChanges::lockHistory);
      MockMvcBuilders.webAppContextSetup(context)
          .apply(springSecurity())
          .build()
          .perform(
              post("/api/v1/patch-changes/admin")
                  .with(
                      jwt()
                          .jwt(token -> token.subject(admin.getId().toString()))
                          .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      """
                      {"label":"0.1","kind":"REBUILD","liveAt":"2000-01-01T00:00:00Z",
                       "options":{"wipeGroups":[],"wipeExceptions":[],
                                  "cancelRefineryOrders":false,"currencyWipe":false,
                                  "homeLocationPrompt":false,"resetReputation":false,
                                  "resetActiveLoadouts":true},
                       "confirmation":"0.1"}
                      """))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("PESSIMISTIC_LOCK"));
      other.commit();
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM patch_change WHERE label = ?", Integer.class, LABEL))
        .isZero();
  }
}
