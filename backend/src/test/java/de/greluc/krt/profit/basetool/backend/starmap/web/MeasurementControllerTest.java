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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectRepository;
import de.greluc.krt.profit.basetool.backend.platform.internal.RequestLoggingFilter;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/** Every signed-in member measures within their budget, nobody else (REQ-MAP-007). */
@SpringBootTest
class MeasurementControllerTest {

  private static final String SYSTEM = "measuringtest";
  private static final String DRIVES = "/api/v1/starmap/measurements/drives";

  /** Measurements a member may send at once. */
  private static final int BUDGET = 60;

  /** More requests than the budget and what refills while they are sent. */
  private static final int FLOOD = 1_000;

  private static final String TRADE_ROUTE_SWITCH = "traderoutes.enabled";

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private WebApplicationContext context;
  @Autowired private StarmapObjectRepository objects;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private JsonMapper json;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private SystemSettings settings;
  @Autowired private JdbcTemplate jdbc;

  /** Writes one line per request. */
  @Autowired private RequestLoggingFilter requestLog;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    StarSystem system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    committed.starSystem(starSystems.saveAndFlush(system).getId());
  }

  @Test
  @DisplayName("a signed-in member without any role measures")
  void aMemberMeasures() throws Exception {
    StarmapObject first = placedObject(0, 0, false);
    StarmapObject second = placedObject(3e9, 4e9, false);
    events.publishEvent(new TravelDataChangedEvent());

    mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(points(first.getId(), second.getId())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.metres").value(5e9))
        .andExpect(jsonPath("$.distanceEstimated").value(false))
        .andExpect(jsonPath("$.sections.length()").value(1))
        .andExpect(jsonPath("$.sections[0].status").value("KNOWN"))
        .andExpect(jsonPath("$.sections[0].metres").value(5e9));
  }

  @Test
  @DisplayName("with the trade-route switch off a measurement answers")
  void theTradeRouteSwitchDoesNotCount() throws Exception {
    final boolean stored = settings.getSettingValue(TRADE_ROUTE_SWITCH).isPresent();
    settings.putSettingValue(TRADE_ROUTE_SWITCH, "false");
    UUID first = placedObject(0, 0, false).getId();
    UUID second = placedObject(3e9, 4e9, false).getId();
    events.publishEvent(new TravelDataChangedEvent());

    MockHttpServletResponse answer = send("member", points(first, second));
    if (!stored) {
      jdbc.update("DELETE FROM system_setting WHERE setting_key = ?", TRADE_ROUTE_SWITCH);
    }

    assertThat(answer.getStatus()).isEqualTo(200);
    assertThat(answer.getContentAsString()).contains("KNOWN");
  }

  @Test
  @DisplayName("an object the map does not show is refused like one there is not")
  void aHiddenPointIsRefusedLikeAnUnknownOne() throws Exception {
    UUID shown = placedObject(0, 0, false).getId();
    UUID hidden = placedObject(3e9, 4e9, true).getId();
    events.publishEvent(new TravelDataChangedEvent());

    MockHttpServletResponse unknown = send("member", points(shown, UUID.randomUUID()));
    MockHttpServletResponse refused = send("member", points(shown, hidden));

    assertThat(unknown.getStatus()).isEqualTo(400);
    assertThat(unknown.getContentAsString())
        .contains("BAD_REQUEST")
        .doesNotContain("error.starmap");
    assertThat(refused.getStatus()).isEqualTo(400);
    assertThat(problem(refused)).isEqualTo(problem(unknown));
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 11})
  @DisplayName("fewer than two and more than ten points are no measurement")
  void anotherNumberOfPointsIsRefused(int number) throws Exception {
    UUID[] points = Stream.generate(UUID::randomUUID).limit(number).toArray(UUID[]::new);

    mockMvc
        .perform(
            post("/api/v1/starmap/measurements")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(points(points)))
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
    assertThat(answer.getHeader("X-Rate-Limit-Limit")).isEqualTo(String.valueOf(BUDGET));
    assertThat(answer.getHeader(HttpHeaders.RETRY_AFTER)).isNotNull();
    assertThat(send("other", twoUnknownPoints()).getStatus()).isEqualTo(400);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"hangarShipId\":\"%1$s\",\"shipTypeId\":\"%1$s\"}"})
  @DisplayName("a ship named by neither or both of its sources is refused")
  void anAmbiguousShipIsRefused(String ship) throws Exception {
    String points = twoUnknownPoints();
    String body =
        points.substring(0, points.length() - 1)
            + ",\"ship\":"
            + ship.formatted(UUID.randomUUID())
            + "}";

    MockHttpServletResponse answer = send("member", body);

    assertThat(answer.getStatus()).isEqualTo(400);
    assertThat(answer.getContentAsString()).contains("VALIDATION_FAILED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"ships", "drives?shipTypeId=00000000-0000-4000-8000-000000000000"})
  @DisplayName("a member reads what they can measure with, nobody else does")
  void theChoicesNeedAMember(String path) throws Exception {
    String url = "/api/v1/starmap/measurements/" + path;

    mockMvc
        .perform(get(url).with(jwt()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("the log of reading the drives does not name the ship type")
  void theLogOfTheDrivesNamesNoShipType() throws Exception {
    MockMvc logged =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilter(requestLog)
            .apply(springSecurity())
            .build();
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    Logger requests = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    Level level = requests.getLevel();
    requests.setLevel(Level.INFO);
    ListAppender<ILoggingEvent> lines = new ListAppender<>();
    lines.start();
    root.addAppender(lines);
    String shipType = UUID.randomUUID().toString();
    try {
      logged
          .perform(get(DRIVES).queryParam("shipTypeId", shipType).with(jwt()))
          .andExpect(status().isOk());
    } finally {
      root.detachAppender(lines);
      requests.setLevel(level);
    }

    assertThat(lines.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .anyMatch(line -> line.contains("GET " + DRIVES + " "))
        .noneMatch(line -> line.contains(shipType));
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

  /** Reads a refusal without what names the single request. */
  private Map<?, ?> problem(MockHttpServletResponse answer) throws Exception {
    Map<?, ?> problem = json.readValue(answer.getContentAsString(), Map.class);
    problem.keySet().removeAll(Set.of("timestamp", "correlationId"));
    return problem;
  }

  private static String twoUnknownPoints() {
    return points(UUID.randomUUID(), UUID.randomUUID());
  }

  private static String points(UUID... ids) {
    return Arrays.stream(ids)
        .map(id -> "\"" + id + "\"")
        .collect(Collectors.joining(",", "{\"points\":[", "]}"));
  }

  private StarmapObject placedObject(double x, double y, boolean hidden) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("MeasuringPoint");
    object.setType("Manmade");
    object.setStarSystem(SYSTEM);
    object.setHideInStarmap(hidden);
    object.setPositionX(x);
    object.setPositionY(y);
    object.setPositionZ(0.0);
    StarmapObject stored = objects.saveAndFlush(object);
    committed.place(stored.getId());
    return stored;
  }
}
