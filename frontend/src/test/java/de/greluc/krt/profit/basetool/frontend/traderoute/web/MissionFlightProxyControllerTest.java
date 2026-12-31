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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.support.RealBackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.MissionFlightBackendClient;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;

/** The relay of a mission route's flights (REQ-TRADE-136, REQ-TRADE-162). */
class MissionFlightProxyControllerTest {

  private static final String ROUTE =
      "/missions/" + UUID.randomUUID() + "/trade-routes/" + UUID.randomUUID();
  private static final String FLIGHT = ROUTE + "/flight";
  private static final String PROXY = "/api/proxy";
  private static final String BACKEND = "/api/v1";
  private static final String START = "{\"startId\":\"" + UUID.randomUUID() + "\"}";

  private MockWebServer server;
  private MockMvc page;

  @BeforeEach
  void setUp() throws Exception {
    server = new MockWebServer();
    server.start();
    page =
        MockMvcBuilders.standaloneSetup(
                new MissionFlightProxyController(
                    new MissionFlightBackendClient(
                        RealBackendApiClient.over(
                            WebClient.builder().baseUrl(server.url("/").toString()).build()))))
            .build();
  }

  @AfterEach
  void tearDown() throws Exception {
    server.shutdown();
  }

  @Test
  void aStartNamesTheRouteAndItsOwnId() throws Exception {
    answer(HttpStatus.OK, MediaType.APPLICATION_JSON, "{\"step\":1}");

    page.perform(started()).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(1));

    RecordedRequest asked = asked();
    assertThat(asked.getMethod()).isEqualTo("POST");
    assertThat(asked.getPath()).isEqualTo(BACKEND + FLIGHT);
    assertThat(asked.getBody().readUtf8()).isEqualTo(START);
  }

  @Test
  void aRouteNobodyFliesHasNoContent() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(204));

    page.perform(get(PROXY + FLIGHT))
        .andExpect(status().isNoContent())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    assertThat(asked().getPath()).isEqualTo(BACKEND + FLIGHT);
  }

  @Test
  void aRouteThatIsGoneStaysAFailure() throws Exception {
    refuse(HttpStatus.NOT_FOUND, "NOT_FOUND");

    page.perform(get(PROXY + FLIGHT)).andExpect(status().isNotFound());
  }

  @Test
  void aRefusedStartKeepsItsReason() throws Exception {
    refuse(HttpStatus.FORBIDDEN, "ACCESS_DENIED");

    page.perform(started()).andExpect(status().isForbidden());
  }

  @Test
  void theEndedFlightsAreReadWhereTheRouteKeepsThem() throws Exception {
    UUID entry = UUID.randomUUID();
    answer(HttpStatus.OK, MediaType.APPLICATION_JSON, "[{\"id\":\"" + entry + "\"}]");
    answer(HttpStatus.OK, MediaType.APPLICATION_JSON, "{\"trades\":[]}");

    page.perform(get(PROXY + ROUTE + "/flights"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(entry.toString()));
    page.perform(get(PROXY + ROUTE + "/flights/" + entry)).andExpect(status().isOk());

    assertThat(asked().getPath()).isEqualTo(BACKEND + ROUTE + "/flights");
    assertThat(asked().getPath()).isEqualTo(BACKEND + ROUTE + "/flights/" + entry);
  }

  private static MockHttpServletRequestBuilder started() {
    return post(PROXY + FLIGHT).contentType(MediaType.APPLICATION_JSON).content(START);
  }

  private void refuse(HttpStatus status, String code) {
    answer(
        status,
        MediaType.APPLICATION_PROBLEM_JSON,
        "{\"status\":" + status.value() + ",\"code\":\"" + code + "\"}");
  }

  private void answer(HttpStatus status, MediaType type, String body) {
    server.enqueue(
        new MockResponse()
            .setResponseCode(status.value())
            .setHeader(HttpHeaders.CONTENT_TYPE, type.toString())
            .setBody(body));
  }

  private RecordedRequest asked() throws InterruptedException {
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    return request;
  }
}
