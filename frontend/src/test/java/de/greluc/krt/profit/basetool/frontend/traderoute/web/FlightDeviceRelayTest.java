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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.support.RealBackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.RouteJobBackendClient;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;

/** What the backend learns of the device a flight is changed from (REQ-TRADE-158). */
class FlightDeviceRelayTest {

  private static final String DEVICE = "X-Flight-Device";
  private static final String PROXY = "/api/proxy/trade-routes";
  private static final String FLIGHT = "/flight/" + UUID.randomUUID();
  private static final String BODY = "{\"routeCounter\":1}";

  private MockWebServer server;
  private MockMvc page;

  @BeforeEach
  void setUp() throws Exception {
    server = new MockWebServer();
    server.start();
    BackendApiClient backend =
        RealBackendApiClient.over(WebClient.builder().baseUrl(server.url("/").toString()).build());
    page =
        MockMvcBuilders.standaloneSetup(
                new FlightProxyController(new FlightBackendClient(backend)),
                new RouteJobProxyController(new RouteJobBackendClient(backend)))
            .build();
  }

  @AfterEach
  void tearDown() throws Exception {
    server.shutdown();
  }

  @ParameterizedTest
  @CsvSource({
    "POST, /flight, PHONE",
    "POST, {flight}/position, PHONE",
    "PUT, {flight}/loading-jobs/00000000-0000-0000-0000-000000000001, DESKTOP",
    "PUT, {flight}/marks, PHONE",
    "POST, {flight}/undo, DESKTOP",
    "POST, {flight}/redo, PHONE",
    "POST, {flight}/ships, DESKTOP",
    "POST, {flight}/finish, PHONE",
    "POST, {flight}/abandon, DESKTOP",
    "POST, /jobs/replan, PHONE",
    "POST, /jobs/optimise, DESKTOP"
  })
  void aFlightWriteTellsTheKindOfItsDevice(String method, String address, String device)
      throws Exception {
    RecordedRequest told = relayed(sent(method, address).header(DEVICE, device));
    RecordedRequest silent = relayed(sent(method, address));

    assertThat(told.getHeader(DEVICE)).isEqualTo(device);
    assertThat(told.getMethod()).isEqualTo(method);
    assertThat(told.getPath()).isEqualTo("/api/v1/trade-routes" + address(address));
    assertThat(told.getBody().readUtf8()).startsWith("{");
    assertThat(silent.getHeader(DEVICE)).isNull();
  }

  @Test
  void anythingButAKnownKindIsRefusedAndNeverRelayed() throws Exception {
    page.perform(sent("POST", "{flight}/undo").header(DEVICE, "Mozilla/5.0"))
        .andExpect(status().isBadRequest());

    assertThat(server.getRequestCount()).isZero();
  }

  @Test
  void theFlightTellsWhichDeviceChangedItLast() throws Exception {
    server.enqueue(
        new MockResponse()
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("{\"step\":1,\"lastDevice\":\"PHONE\"}"));

    page.perform(get(PROXY + "/flight"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastDevice").value("PHONE"));
  }

  private RecordedRequest relayed(MockHttpServletRequestBuilder call) throws Exception {
    server.enqueue(
        new MockResponse()
            .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .setBody("{}"));
    page.perform(call).andExpect(status().is2xxSuccessful());
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    return request;
  }

  private static MockHttpServletRequestBuilder sent(String method, String address) {
    return request(HttpMethod.valueOf(method), PROXY + address(address))
        .contentType(MediaType.APPLICATION_JSON)
        .content(BODY);
  }

  private static String address(String template) {
    return template.replace("{flight}", FLIGHT);
  }
}
