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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The endpoints that share routes and open shared ones (REQ-TRADE-087 to REQ-TRADE-092). */
@SpringBootTest
@Transactional
class SharedRoutesControllerTest {

  private static final String PATH = "/api/v1/trade-routes/shared";
  private static final String UNKNOWN_CODE = "0000000000";

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private ShareLookup lookup;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private MockMvc mockMvc;
  private UUID member;
  private UUID recipient;
  private RouteBase source;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("SharedRoutes" + UUID.randomUUID());
    member = accounts.member("one").getId();
    recipient = accounts.member("two").getId();
    settings.putSettingValue("traderoutes.enabled", "true");
    source =
        JobsForSaving.ended(
            jobs, new JobOwner(member, RouteJobChannel.WEB), new RandomRoutes().route());
  }

  @Test
  void aRouteIsSharedListedAndRevoked() throws Exception {
    String shared = shareAs(member);
    String id = JsonPath.read(shared, "$.id");
    perform(get(PATH), "", member)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].name").value("Ore run"))
        .andExpect(jsonPath("$[0].code").value((String) JsonPath.read(shared, "$.code")));
    perform(get(PATH), "", recipient).andExpect(jsonPath("$.length()").value(0));
    perform(delete(PATH + "/" + id), "", recipient).andExpect(status().isNotFound());

    perform(delete(PATH + "/" + id), "", member).andExpect(status().isNoContent());

    perform(delete(PATH + "/" + id), "", member).andExpect(status().isNotFound());
  }

  @Test
  void aRecipientGetsTheRouteWithoutItsSharerAndChangesNothingStored() throws Exception {
    String shared = shareAs(member);
    String code = JsonPath.read(shared, "$.code");
    entityManager.flush();
    List<Map<String, Object>> before = jdbc.queryForList("SELECT * FROM trade_route_shared");

    String opened =
        open(code.toLowerCase(Locale.ROOT), recipient)
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.name").value("Ore run"))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.sharedAt").value((String) JsonPath.read(shared, "$.sharedAt")))
            .andExpect(jsonPath("$.job.kind").value("REPLAN"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    RouteJob job =
        await()
            .pollInSameThread()
            .until(
                () ->
                    jobs.read(
                        UUID.fromString(JsonPath.read(opened, "$.job.id")),
                        new JobOwner(recipient, RouteJobChannel.WEB)),
                read -> read.status().isEnded());
    assertThat(job.result().deviations()).isNotNull();
    assertThat(job.result().routes())
        .singleElement()
        .extracting(TradeRoute::title)
        .isEqualTo(JsonPath.read(shared, "$.title"));
    assertThat(opened).doesNotContain(member.toString(), "sharer", "note");
    entityManager.flush();
    assertThat(jdbc.queryForList("SELECT * FROM trade_route_shared"))
        .usingRecursiveComparison()
        .isEqualTo(before);
  }

  @Test
  void aRecipientLearnsNoStartingCapital() throws Exception {
    String secret = "8765432";
    RouteRequest limited =
        JobsForSaving.REQUEST.withShips(
            List.of(
                new RouteShipEntry(
                    UUID.randomUUID(), null, null, null, 0, Long.valueOf(secret), null, null)));
    RouteBase job =
        JobsForSaving.ended(
            jobs,
            new JobOwner(member, RouteJobChannel.WEB),
            new RandomRoutes().route(),
            limited,
            JobsForSaving.SHIPS);
    String fromJob = "\"source\":{\"jobId\":\"%s\",\"routeIndex\":0}".formatted(job.jobId());
    String saved =
        perform(post("/api/v1/trade-routes/saved"), "{\"name\":\"mine\"," + fromJob + "}", member)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String fromSaved = "\"savedRouteId\":\"" + JsonPath.read(saved, "$.id") + "\"";

    for (String shareOf : List.of(fromJob, fromSaved)) {
      String shared =
          perform(post(PATH), "{\"name\":\"n\"," + shareOf + "}", member)
              .andExpect(status().isCreated())
              .andReturn()
              .getResponse()
              .getContentAsString();
      String opened =
          open(JsonPath.read(shared, "$.code"), recipient)
              .andExpect(status().isAccepted())
              .andExpect(jsonPath("$.job.request.ships.length()").value(1))
              .andReturn()
              .getResponse()
              .getContentAsString();

      assertThat(shared + opened + endedJob(JsonPath.read(opened, "$.job.id")))
          .doesNotContain(secret);
    }
  }

  @Test
  void aRevokedAnUnknownAndAMalformedCodeAnswerAlike() throws Exception {
    String shared = shareAs(member);
    String code = JsonPath.read(shared, "$.code");
    perform(delete(PATH + "/" + JsonPath.read(shared, "$.id")), "", member);

    Set<String> details = new HashSet<>();
    for (String tried : List.of(code, UNKNOWN_CODE, "no code")) {
      details.add(
          JsonPath.read(
              open(tried, recipient)
                  .andExpect(status().isNotFound())
                  .andReturn()
                  .getResponse()
                  .getContentAsString(),
              "$.detail"));
    }
    assertThat(details).hasSize(1);
  }

  @Test
  void openingSpendsTheOneBudgetForLookups() throws Exception {
    open(UNKNOWN_CODE, recipient).andExpect(status().isNotFound());
    ResultActions answer;
    Instant spentUntil;
    do {
      spentUntil = Instant.now().plusSeconds(spendTheLookups());
      answer = open(UNKNOWN_CODE, recipient);
    } while (!Instant.now().isBefore(spentUntil));

    answer
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
  }

  /**
   * Looks codes up until the recipient's budget is spent.
   *
   * @return whole seconds that surely pass before it admits another lookup
   */
  private long spendTheLookups() {
    while (true) {
      try {
        lookup.open(UNKNOWN_CODE, recipient);
      } catch (NotFoundException _) {
        continue;
      } catch (RateLimitExceededException refused) {
        return refused.getRetryAfterSeconds() - 1;
      }
    }
  }

  @Test
  void whatTheRulesRefuseIsNotShared() throws Exception {
    String job = "\"source\":{\"jobId\":\"%s\",\"routeIndex\":0}".formatted(source.jobId());
    String routeId = "\"savedRouteId\":\"" + UUID.randomUUID() + "\"";
    for (String body :
        List.of(
            job,
            job + ",\"name\":\" \"",
            job + ",\"name\":\"" + "n".repeat(81) + "\"",
            job + ",\"name\":\"n\",\"note\":\"mine\"",
            job + ",\"name\":\"n\"," + routeId,
            "\"name\":\"n\"")) {
      perform(post(PATH), "{" + body + "}", member).andExpect(status().isBadRequest());
    }
    perform(post(PATH), "{\"name\":\"n\"," + routeId + "}", member)
        .andExpect(status().isNotFound());

    perform(get(PATH), "", member).andExpect(jsonPath("$.length()").value(0));
  }

  /** Waits for the end of a job of the recipient and returns it as the web answers it. */
  private String endedJob(String id) throws Exception {
    await()
        .pollInSameThread()
        .until(() ->
            jobs.read(UUID.fromString(id), new JobOwner(recipient, RouteJobChannel.WEB))
                .status()
                .isEnded());
    return perform(get("/api/v1/trade-routes/jobs/" + id), "", recipient)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private String shareAs(UUID sharer) throws Exception {
    return perform(
            post(PATH),
            "{\"source\":{\"jobId\":\"%s\",\"routeIndex\":0},\"name\":\"Ore run\"}"
                .formatted(source.jobId()),
            sharer)
        .andExpect(status().isCreated())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private ResultActions open(String code, UUID opener) throws Exception {
    return perform(post(PATH + "/open"), "{\"code\":\"" + code + "\"}", opener);
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, String body, UUID caller)
      throws Exception {
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
