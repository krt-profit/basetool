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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PLAN;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.READ;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** The catalogue and the times a trade-route request is built from (REQ-TXCH-007, -008). */
@SpringBootTest
class ExchangeTradeRouteReadsTest {

  private static final String CATALOG = "/catalog";
  private static final String SETTINGS = "/settings";

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void theCatalogueNamesAShipTypeThatCanFlyARoute() throws Exception {
    UUID hauler = world.shipType(96);

    MockHttpServletResponse answer = world.read(CATALOG, PLAN);

    JsonNode catalog = ExchangeTradeRouteWorld.assertAnswers(answer, 200);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-catalog.schema.json", answer.getContentAsString(), "the catalogue");
    assertThat(catalog.path("dataVersion").asString()).isNotBlank();
    assertThat(catalog.path("shipTypes").valueStream())
        .filteredOn(type -> hauler.toString().equals(type.path("bt").asString()))
        .singleElement()
        .satisfies(type -> assertThat(type.path("scu").asInt()).isEqualTo(96));
  }

  @Test
  void aChangedShipTypeShowsInTheCatalogueThoughTheDataVersionStays() throws Exception {
    UUID hauler = world.shipType(96);
    context.publishEvent(new TravelDataChangedEvent());
    String before =
        ExchangeTradeRouteWorld.assertAnswers(world.read(CATALOG, PLAN), 200)
            .path("dataVersion")
            .asString();
    jdbc.update("UPDATE ship_type SET scu = 192 WHERE id = ?", hauler);
    context.publishEvent(new TravelDataChangedEvent());

    JsonNode catalog = ExchangeTradeRouteWorld.assertAnswers(world.read(CATALOG, PLAN), 200);

    assertThat(catalog.path("dataVersion").asString()).isEqualTo(before);
    assertThat(catalog.path("shipTypes").valueStream())
        .filteredOn(type -> hauler.toString().equals(type.path("bt").asString()))
        .singleElement()
        .satisfies(type -> assertThat(type.path("scu").asInt()).isEqualTo(192));
  }

  @Test
  void theSettingsAreTheDefaultsUntilTheMemberSetsTheirOwn() throws Exception {
    MockHttpServletResponse unset = world.read(SETTINGS, PLAN);
    JsonNode defaults = ExchangeTradeRouteWorld.assertAnswers(unset, 200);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-settings.schema.json", unset.getContentAsString(), "the times");
    assertThat(defaults.path("version").asLong()).isZero();
    assertThat(defaults.at("/stopOverheads/city").asInt()).isEqualTo(10);

    jdbc.update(
        "INSERT INTO trade_route_stop_overheads (user_id, version, city_overhead_minutes)"
            + " VALUES (?, 4, 33)",
        world.member());

    JsonNode own = ExchangeTradeRouteWorld.assertAnswers(world.read(SETTINGS, PLAN), 200);
    assertThat(own.path("version").asLong()).isEqualTo(4);
    assertThat(own.at("/stopOverheads/city").asInt()).isEqualTo(33);
    assertThat(own.at("/stopOverheads/outpost")).isEqualTo(defaults.at("/stopOverheads/outpost"));
    assertThat(own.path("convoySurcharges")).isEqualTo(defaults.path("convoySurcharges"));
  }

  @ParameterizedTest
  @ValueSource(strings = {CATALOG, SETTINGS})
  void aClientWithOnlyOtherTradeRouteScopesIsRefused(String path) throws Exception {
    ExchangeTradeRouteWorld.assertRefused(
        world.read(path, READ + "," + WRITE), 403, "SCOPE_MISSING");
  }

  @ParameterizedTest
  @ValueSource(strings = {CATALOG, SETTINGS})
  void aMemberWithoutTheMemberRoleIsRefused(String path) throws Exception {
    UUID guest = world.member(Roles.BANK_EMPLOYEE);

    assertThat(
            world
                .perform(get(ExchangeTradeRouteWorld.PATH + path), guest, world.client(), PLAN)
                .getStatus())
        .isEqualTo(403);
  }

  /** The gateway answers such a path itself; nobody acts for a member on a path no route serves. */
  @ParameterizedTest
  @ValueSource(strings = {"", "/nothing", "/jobs/nothing/at-all"})
  void aPathNoRouteServesIsRefusedWhateverTheSwitchSays(String path) throws Exception {
    ExchangeTradeRouteWorld.assertRefused(world.read(path, PLAN), 403, "ACTING_MEMBER_REFUSED");

    world.switchTool(false);

    ExchangeTradeRouteWorld.assertRefused(world.read(path, PLAN), 403, "ACTING_MEMBER_REFUSED");
  }

  @ParameterizedTest
  @ValueSource(strings = {CATALOG, SETTINGS})
  void aSwitchedOffToolHasNoRoutes(String path) throws Exception {
    world.switchTool(false);

    ExchangeTradeRouteWorld.assertRefused(world.read(path, PLAN), 404, "TRADE_ROUTES_DISABLED");
  }
}
