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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The endpoints of the caller's own saved routes (REQ-TRADE-080 to REQ-TRADE-083). */
@SpringBootTest
@Transactional
class SavedRoutesControllerTest {

  private static final String PATH = "/api/v1/trade-routes/saved";

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;

  private MockMvc mockMvc;
  private UUID member;
  private RouteBase source;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    member =
        HangarFixtures.of(context).withTag("SavedRoutes" + UUID.randomUUID()).member("one").getId();
    settings.putSettingValue("traderoutes.enabled", "true");
    source =
        JobsForSaving.ended(
            jobs, new JobOwner(member, RouteJobChannel.WEB), new RandomRoutes().route());
  }

  @Test
  void aRouteIsSavedListedRenamedReplacedAndDeleted() throws Exception {
    String id =
        JsonPath.read(
            save(",\"name\":\"Ore run\"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ore run"))
                .andExpect(jsonPath("$.stops").value(9))
                .andReturn()
                .getResponse()
                .getContentAsString(),
            "$.id");
    perform(put(PATH + "/" + id + "/label"), "{\"name\":\"Gold run\",\"labelVersion\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.labelVersion").value(1));
    perform(put(PATH + "/" + id + "/label"), "{\"name\":\"Late\",\"labelVersion\":0}")
        .andExpect(status().isConflict());
    perform(put(PATH + "/" + id + "/content"), body(",\"contentVersion\":0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.contentVersion").value(1));
    perform(get(PATH), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].name").value("Gold run"));
    perform(delete(PATH + "/" + id), "").andExpect(status().isBadRequest());
    perform(delete(PATH + "/" + id + "?contentVersion=0"), "").andExpect(status().isConflict());
    perform(delete(PATH + "/" + id + "?contentVersion=1"), "").andExpect(status().isNoContent());
    perform(delete(PATH + "/" + id + "?contentVersion=1"), "").andExpect(status().isNotFound());
  }

  @Test
  void anOpenedRouteWhoseTerminalsAreGoneIsShownAsItWasStored() throws Exception {
    String saved = save(",\"name\":\"Ore run\"").andReturn().getResponse().getContentAsString();
    String id = JsonPath.read(saved, "$.id");

    String opened =
        perform(post(PATH + "/" + id + "/open"), "")
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.route.lastOpen").value("NOT_COMPUTABLE"))
            .andExpect(jsonPath("$.route.contentVersion").value(0))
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
                        new JobOwner(member, RouteJobChannel.WEB)),
                read -> read.status().isEnded());
    assertThat(job.result().deviations().computable()).isFalse();
    assertThat(job.result().routes())
        .singleElement()
        .extracting(TradeRoute::title)
        .isEqualTo(JsonPath.read(saved, "$.title"));
    perform(post(PATH + "/" + UUID.randomUUID() + "/open"), "").andExpect(status().isNotFound());
  }

  @Test
  void aStoredRouteIsReadAsItIsWithoutAJobOrAWrite() throws Exception {
    String saved = save(",\"name\":\"Ore run\"").andReturn().getResponse().getContentAsString();
    String id = JsonPath.read(saved, "$.id");

    perform(get(PATH + "/" + id), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.name").value("Ore run"))
        .andExpect(jsonPath("$.summary.snapshotAt").isNotEmpty())
        .andExpect(jsonPath("$.plan.title").value(JsonPath.<String>read(saved, "$.title")))
        .andExpect(jsonPath("$.plan.stops.length()").value(10))
        .andExpect(jsonPath("$.job").doesNotExist());

    assertThat(perform(get(PATH), "").andReturn().getResponse().getContentAsString())
        .isEqualTo("[" + saved + "]");
  }

  @Test
  void aForeignAndAMissingRouteAnswerAlike() throws Exception {
    String saved = save(",\"name\":\"Ore run\"").andReturn().getResponse().getContentAsString();
    member =
        HangarFixtures.of(context).withTag("Stranger" + UUID.randomUUID()).member("two").getId();

    for (Object id : new Object[] {JsonPath.<String>read(saved, "$.id"), UUID.randomUUID()}) {
      perform(get(PATH + "/" + id), "")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"))
          .andExpect(jsonPath("$.detail").value("Saved route not found"));
    }
  }

  @Test
  void aSavedRouteIsThereAgainOnceTheToolIsBackOn() throws Exception {
    save(",\"name\":\"Ore run\"").andExpect(status().isCreated());
    String before = perform(get(PATH), "").andReturn().getResponse().getContentAsString();

    settings.putSettingValue("traderoutes.enabled", "false");
    perform(get(PATH), "")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTES_DISABLED"));
    settings.putSettingValue("traderoutes.enabled", "true");

    assertThat(perform(get(PATH), "").andReturn().getResponse().getContentAsString())
        .isEqualTo(before)
        .contains("Ore run");
  }

  @Test
  void whatTheRulesRefuseIsNotStored() throws Exception {
    save("").andExpect(status().isBadRequest());
    save(",\"name\":\" \"").andExpect(status().isBadRequest());
    save(",\"name\":\"" + "n".repeat(81) + "\"").andExpect(status().isBadRequest());
    save(",\"name\":\"n\",\"note\":\"" + "n".repeat(501) + "\"").andExpect(status().isBadRequest());
    save(",\"name\":\"n\",\"snapshot\":{\"profit\":1}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    perform(post(PATH), "{\"name\":\"n\"}").andExpect(status().isBadRequest());
    perform(
            post(PATH),
            "{\"name\":\"n\",\"source\":{\"jobId\":\"%s\",\"routeIndex\":0}}"
                .formatted(UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_JOB_EXPIRED"));

    perform(get(PATH), "").andExpect(jsonPath("$.length()").value(0));
  }

  private ResultActions save(String more) throws Exception {
    return perform(post(PATH), body(more));
  }

  private String body(String more) {
    return "{\"source\":{\"jobId\":\"%s\",\"routeIndex\":0}%s}".formatted(source.jobId(), more);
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
