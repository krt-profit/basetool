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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What a member reads of the others' reports. The route data comes from a transaction of its own,
 * so the reports are committed and removed again.
 */
@SpringBootTest
class StopRatingAggregatesTest {

  private static final String SWITCH = "traderoutes.enabled";

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;

  private final UUID terminal = UUID.randomUUID();
  private MockMvc mockMvc;
  private List<UUID> reporters;
  private UUID reader;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures accounts = HangarFixtures.of(context).withTag("Aggregates" + UUID.randomUUID());
    reporters =
        Stream.of("first", "second", "third", "fourth", "fifth")
            .map(name -> accounts.member(name).getId())
            .toList();
    reader = accounts.member("reader").getId();
    settings.putSettingValue(SWITCH, "true");
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, 'Aggregate desk')", terminal);
  }

  @AfterEach
  void removeWhatWasCommitted() {
    settings.putSettingValue(SWITCH, "false");
    jdbc.update("DELETE FROM terminal WHERE id = ?", terminal);
    for (UUID account : Stream.concat(reporters.stream(), Stream.of(reader)).toList()) {
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", account);
      jdbc.update("DELETE FROM app_user WHERE id = ?", account);
    }
    events.publishEvent(new TradeCatalogueChangedEvent());
  }

  @Test
  void theOthersReadTheAggregateAndNothingOfTheReportOrItsMember() throws Exception {
    Instant reportedAt = Instant.now().minus(1, ChronoUnit.HOURS);
    for (UUID reporter : reporters) {
      jdbc.update(
          "INSERT INTO trade_route_stop_rating (id, user_id, scale, terminal_id, rating,"
              + " reported_at, report_day, origin)"
              + " VALUES (?, ?, 'BUGS', ?, 4, ?, ?, 'some-client')",
          UUID.randomUUID(),
          reporter,
          terminal,
          Timestamp.from(reportedAt),
          LocalDate.ofInstant(reportedAt, ZoneOffset.UTC));
    }
    events.publishEvent(new TradeCatalogueChangedEvent());

    String body =
        mockMvc
            .perform(
                get("/api/v1/trade-routes/ratings")
                    .with(
                        jwt()
                            .jwt(token -> token.subject(reader.toString()))
                            .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    JsonNode answer = json.readTree(body);
    assertThat(answer.propertyNames())
        .containsExactlyInAnyOrder(
            "dataVersion",
            "own",
            "places",
            "ratings",
            "reportable",
            "rules",
            "terminals",
            "minimumMembers",
            "distributionMembers");
    assertThat(answer.path("own")).isEmpty();
    JsonNode rating =
        answer
            .path("ratings")
            .valueStream()
            .filter(shown -> terminal.toString().equals(terminalOf(shown)))
            .findFirst()
            .orElseThrow();
    assertThat(rating.propertyNames())
        .containsExactlyInAnyOrder("object", "value", "members", "ageDays", "distribution");
    assertThat(rating.path("object").propertyNames())
        .containsExactlyInAnyOrder("scale", "placeId", "terminalId", "commodityId", "side");
    assertThat(rating.path("distribution").path(0).propertyNames())
        .containsExactlyInAnyOrder("value", "percent");
    assertThat(rating.path("members").asInt()).isEqualTo(reporters.size());
    assertThat(body)
        .doesNotContain(reporters.stream().map(UUID::toString).toList())
        .doesNotContain("some-client");
  }

  private static String terminalOf(JsonNode rating) {
    return rating.path("object").path("terminalId").asString();
  }
}
