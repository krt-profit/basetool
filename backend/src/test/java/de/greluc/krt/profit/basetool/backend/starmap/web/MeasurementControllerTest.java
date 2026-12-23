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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Every signed-in member measures within their budget, nobody else (REQ-MAP-007). */
@SpringBootTest
class MeasurementControllerTest {

  /** Measurements a member may send at once. */
  private static final int BUDGET = 60;

  /** More requests than the budget and what refills while they are sent. */
  private static final int FLOOD = 1_000;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private WebApplicationContext context;
  @Autowired private StarmapObjectRepository objects;
  @Autowired private ApplicationEventPublisher events;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @DisplayName("a signed-in member without any role measures")
  void aMemberMeasures() throws Exception {
    String first = placedObject();
    String second = placedObject();
    events.publishEvent(new TravelDataChangedEvent());

    mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(points(first, second)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sections.length()").value(1))
        .andExpect(jsonPath("$.sections[0].status").isString());
  }

  @Test
  @DisplayName("an object the catalogue does not hold is refused with the reason")
  void anUnknownPointIsRefused() throws Exception {
    MockHttpServletResponse answer = send("member", twoUnknownPoints());

    assertThat(answer.getStatus()).isEqualTo(400);
    assertThat(answer.getContentAsString()).contains("BAD_REQUEST").doesNotContain("error.starmap");
  }

  @Test
  @DisplayName("a single point is no measurement")
  void aSinglePointIsRefused() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"points\":[\"" + UUID.randomUUID() + "\"]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  @DisplayName("nobody measures without signing in")
  void anAnonymousCallIsRefused() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .contentType(MediaType.APPLICATION_JSON)
                .content(twoUnknownPoints()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("over the budget the answer is 429 with Retry-After")
  void overTheBudgetAMemberWaits() throws Exception {
    int answered = 0;
    MockHttpServletResponse answer = send("busy", twoUnknownPoints());
    while (answer.getStatus() != 429 && answered < FLOOD) {
      answered++;
      answer = send("busy", twoUnknownPoints());
    }

    assertThat(answered).isBetween(BUDGET, FLOOD - 1);
    assertThat(answer.getHeader(HttpHeaders.RETRY_AFTER)).isNotNull();
    assertThat(send("other", twoUnknownPoints()).getStatus()).isEqualTo(400);
  }

  private MockHttpServletResponse send(String member, String body) throws Exception {
    return mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .with(jwt().jwt(token -> token.subject(member)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse();
  }

  private static String twoUnknownPoints() {
    return points(UUID.randomUUID().toString(), UUID.randomUUID().toString());
  }

  private static String points(String first, String second) {
    return "{\"points\":[\"" + first + "\",\"" + second + "\"]}";
  }

  private String placedObject() {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("MeasuringPoint");
    object.setType("Manmade");
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    StarmapObject stored = objects.saveAndFlush(object);
    committed.place(stored.getId());
    return stored.getId().toString();
  }
}
