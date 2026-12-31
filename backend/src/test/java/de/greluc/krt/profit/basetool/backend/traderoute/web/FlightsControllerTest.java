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
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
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

/** The endpoints of the caller's flight and its history (REQ-TRADE-133 to REQ-TRADE-151). */
@SpringBootTest
@Transactional
class FlightsControllerTest {

  private static final String FLIGHT = "/api/v1/trade-routes/flight";
  private static final String HISTORY = "/api/v1/trade-routes/flight-history";

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;
  private UUID member;
  private RouteBase source;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    member =
        HangarFixtures.of(context).withTag("Flights" + UUID.randomUUID()).member("one").getId();
    settings.putSettingValue("traderoutes.enabled", "true");
    source =
        JobsForSaving.ended(
            jobs, new JobOwner(member, RouteJobChannel.WEB), new RandomRoutes().route());
  }

  @Test
  void aFlightIsStartedMovedMarkedAbandonedAndListed() throws Exception {
    perform(get(FLIGHT), "").andExpect(status().isNoContent());
    String id =
        JsonPath.read(
            start("")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.step").value(0))
                .andExpect(jsonPath("$.sourceKind").value("COMPUTED"))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    String flight = FLIGHT + "/" + id;

    start("")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_FLIGHT_RUNNING"));
    perform(post(flight + "/position"), "{\"fromStep\":0,\"toStep\":1,\"stepCounter\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.step").value(1))
        .andExpect(jsonPath("$.stepCounter").value(1));
    perform(post(flight + "/position"), "{\"fromStep\":1,\"toStep\":0}")
        .andExpect(status().isBadRequest());
    perform(post(flight + "/position"), "{\"fromStep\":0,\"toStep\":2,\"stepCounter\":1}")
        .andExpect(status().isConflict());
    perform(put(flight + "/marks"), "{\"marks\":[],\"routeCounter\":7}")
        .andExpect(status().isConflict());
    perform(post(flight + "/undo"), "{\"routeCounter\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routeCounter").value(0));
    perform(post(flight + "/redo"), "{\"routeCounter\":0}").andExpect(status().isOk());
    perform(post(flight + "/finish"), "{\"routeCounter\":0}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_POSITION_INVALID"));
    perform(put(flight + "/loading-jobs/" + UUID.randomUUID()), "{\"ticked\":true,\"version\":0}")
        .andExpect(status().isNotFound());
    String ended =
        perform(post(flight + "/abandon"), "{\"routeCounter\":0}")
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    perform(get(FLIGHT), "").andExpect(status().isNoContent());
    perform(post(flight + "/position"), "{\"fromStep\":1,\"toStep\":2,\"stepCounter\":1}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_NO_FLIGHT"));

    String listed =
        perform(get(HISTORY), "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].outcome").value("ABANDONED"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String entryId = JsonPath.read(listed, "$[0].id");
    assertThat(JsonPath.<String>read(ended, "$.historyEntryId")).isEqualTo(entryId);
    String entry = HISTORY + "/" + entryId;
    perform(get(entry), "").andExpect(status().isOk());
    perform(post(entry + "/save"), "{\"name\":\" \"}").andExpect(status().isBadRequest());
    perform(post(HISTORY + "/" + UUID.randomUUID() + "/save"), "{\"name\":\"Ore run\"}")
        .andExpect(status().isNotFound());
    perform(post(entry + "/replan"), "").andExpect(status().isAccepted());
    perform(delete(entry), "").andExpect(status().isNoContent());
    perform(delete(entry), "").andExpect(status().isNotFound());
  }

  @Test
  void aRunningFlightTellsHowAPriceMoved_andAnEndedOneDoesNot() throws Exception {
    String started =
        start("").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String trade = "$.route.stops[0].trades[0]";
    priceMoved(
        UUID.fromString(JsonPath.read(started, "$.route.stops[0].terminalId")),
        UUID.fromString(JsonPath.read(started, trade + ".commodityId")));

    perform(get(FLIGHT), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath(trade + ".cautiousPrice").exists())
        .andExpect(jsonPath(trade + ".priceRange.state").value("MOVED"))
        .andExpect(jsonPath(trade + ".priceRange.beforePatch").value(false));

    String flight = FLIGHT + "/" + JsonPath.<String>read(started, "$.id");
    String ended =
        perform(post(flight + "/abandon"), "{\"routeCounter\":0}")
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    perform(get(HISTORY + "/" + JsonPath.<String>read(ended, "$.historyEntryId")), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath(trade + ".commodityId").exists())
        .andExpect(jsonPath(trade + ".priceRange").doesNotExist());
  }

  private void priceMoved(UUID terminal, UUID commodity) {
    jdbc.update("DELETE FROM external_sync_run WHERE aggregate = 'COMMODITY_PRICE_RANGE'");
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, ?)", terminal, "Desk " + terminal);
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        commodity,
        "Ore " + commodity);
    UUID price = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id, price_buy, price_sell,"
            + " date_modified) VALUES (?, ?, ?, 100, 100, now())",
        price,
        commodity,
        terminal);
    for (int daysAgo = 1; daysAgo <= 2; daysAgo++) {
      jdbc.update(
          "INSERT INTO trade_price_report (material_price_id, reported_at, price_buy, price_sell)"
              + " VALUES (?, now() - make_interval(days => ?), ?, ?)",
          price,
          daysAgo,
          100 + daysAgo,
          100 + daysAgo);
    }
  }

  @Test
  void thePageNamesItsDevice_andAnUnknownWordIsNoError() throws Exception {
    String id =
        JsonPath.read(
            perform(post(FLIGHT).header("X-Flight-Device", "DESKTOP"), started(""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lastDevice").value("DESKTOP"))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    String position = FLIGHT + "/" + id + "/position";

    perform(
            post(position).header("X-Flight-Device", "PHONE"),
            "{\"fromStep\":0,\"toStep\":1,\"stepCounter\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastDevice").value("PHONE"));
    perform(
            post(position).header("X-Flight-Device", "TOASTER"),
            "{\"fromStep\":1,\"toStep\":0,\"stepCounter\":1}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.step").value(0))
        .andExpect(jsonPath("$.lastDevice").doesNotExist());
  }

  @Test
  void whatTheRulesRefuseIsNotStored() throws Exception {
    start(",\"snapshot\":{\"profit\":1}").andExpect(status().isBadRequest());
    start(",\"sourceKind\":\"SAVED\"").andExpect(status().isBadRequest());
    start(",\"savedRouteId\":\"" + UUID.randomUUID() + "\"").andExpect(status().isBadRequest());
    start(",\"sourceKind\":\"SAVED\",\"savedRouteId\":\"" + UUID.randomUUID() + "\"")
        .andExpect(status().isNotFound());
    perform(post(FLIGHT), started(null, source.jobId(), "")).andExpect(status().isBadRequest());
    perform(post(FLIGHT), started(UUID.randomUUID(), UUID.randomUUID(), ""))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_JOB_EXPIRED"));

    perform(get(FLIGHT), "").andExpect(status().isNoContent());
  }

  @Test
  void aRepeatedStartAnswersItsFlight_andStartsNothingOnceThatEnded() throws Exception {
    UUID startId = UUID.randomUUID();
    String body = started(startId, source.jobId(), "");
    String id =
        JsonPath.read(
            perform(post(FLIGHT), body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startId").value(startId.toString()))
                .andExpect(jsonPath("$.startedFrom.jobId").value(source.jobId().toString()))
                .andExpect(jsonPath("$.startedFrom.routeIndex").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");

    perform(post(FLIGHT), body)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(id));
    perform(post(FLIGHT + "/" + id + "/abandon"), "{\"routeCounter\":0}")
        .andExpect(status().isOk());

    perform(post(FLIGHT), body)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_FLIGHT_START_USED"));
    perform(get(FLIGHT), "").andExpect(status().isNoContent());
  }

  @Test
  void theSwitchClosesTheFlightAndItsHistory_andTheDataStays() throws Exception {
    String ended =
        JsonPath.read(
            start("")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    perform(post(FLIGHT + "/" + ended + "/abandon"), "{\"routeCounter\":0}")
        .andExpect(status().isOk());
    start("").andExpect(status().isCreated());
    settings.putSettingValue("traderoutes.enabled", "false");

    for (String path : new String[] {FLIGHT, HISTORY}) {
      perform(get(path), "")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRADE_ROUTES_DISABLED"));
    }

    settings.putSettingValue("traderoutes.enabled", "true");
    perform(get(FLIGHT), "").andExpect(status().isOk());
    perform(get(HISTORY), "").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
  }

  private ResultActions start(String more) throws Exception {
    return perform(post(FLIGHT), started(more));
  }

  private String started(String more) {
    return started(UUID.randomUUID(), source.jobId(), more);
  }

  private static String started(UUID startId, UUID job, String more) {
    String id = startId == null ? "null" : "\"" + startId + "\"";
    return "{\"startId\":%s,\"jobId\":\"%s\",\"routeIndex\":0%s}".formatted(id, job, more);
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(member.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
