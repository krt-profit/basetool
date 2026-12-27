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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteShipResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TravelLegTimes;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** The starmap and a trade route time a ship with an active loadout alike (REQ-LOADOUT-044). */
@SpringBootTest
class JourneyTimesAgreeTest {

  private static final String SYSTEM = "journeytimestest";
  private static final double FACTORY_SPEED = 100_000_000;
  private static final double APART = 2e11;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private WebApplicationContext context;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private StarmapObjectRepository objects;
  @Autowired private TerminalRepository terminals;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private TransactionTemplate transactions;
  @Autowired private EntityManager entityManager;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ActiveLoadoutService marks;
  @Autowired private RouteShipResolver routeShips;
  @Autowired private TravelGeometrySource geometries;

  private UUID here;
  private UUID there;
  private UUID deskHere;
  private UUID deskThere;

  @Test
  void theStarmapAndATradeRouteTimeAShipWithItsActiveLoadoutAlike() {
    StarSystem system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    committed.starSystem(starSystems.saveAndFlush(system).getId());
    here = station(0);
    there = station(APART);
    deskHere = terminalAt(here);
    deskThere = terminalAt(there);
    events.publishEvent(new TravelDataChangedEvent());

    transactions.executeWithoutResult(status -> {
      status.setRollbackOnly();
      HangarFixtures hangar = HangarFixtures.of(context).withTag("Journey" + UUID.randomUUID());
      EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
      parts.type.setVehicleKind(ShipVehicleKind.SPACESHIP);
      parts.type.setScu(BigDecimal.TEN);
      UUID factoryDrive = parts.item("Drive", "QuantumDrive", 1);
      final UUID fasterDrive = parts.item("Faster drive", "QuantumDrive", 1);
      parts.shipPort(null, "drive", "QuantumDrive", 1, factoryDrive);
      PartValueFixtures values = new PartValueFixtures(entityManager);
      values.quantumDrive(factoryDrive, FACTORY_SPEED);
      values.quantumDrive(fasterDrive, 2 * FACTORY_SPEED);
      User owner = hangar.member("owner");
      Ship ship = hangar.ship(owner, parts.type);

      final double onFactoryDrive = routeSeconds(owner, ship);
      assertThat(starmapSeconds(owner, ship)).isCloseTo(onFactoryDrive, within(1e-6));

      fly(owner, ship, fasterDrive);
      double onLoadout = routeSeconds(owner, ship);
      assertThat(starmapSeconds(owner, ship)).isCloseTo(onLoadout, within(1e-6));
      assertThat(onLoadout).isLessThan(onFactoryDrive);
    });
  }

  private void fly(User owner, Ship ship, UUID drive) {
    UUID loadout =
        loadouts.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Fast", null)).id();
    equipment.save(
        owner.getId(),
        loadout,
        new LoadoutEquipmentRequest(0L, List.of(entry("drive", drive)), null, List.of()));
    marks.change(owner.getId(), ship.getId(), new ActiveLoadoutRequest(loadout, 0L));
    entityManager.flush();
    entityManager.clear();
  }

  private double starmapSeconds(User owner, Ship ship) {
    try {
      String answer =
          MockMvcBuilders.webAppContextSetup(context)
              .apply(springSecurity())
              .build()
              .perform(
                  post("/api/v1/starmap/measurements")
                      .with(jwt().jwt(token -> token.subject(owner.getId().toString())))
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          "{\"points\":[\"%s\",\"%s\"],\"ship\":{\"hangarShipId\":\"%s\"}}"
                              .formatted(here, there, ship.getId())))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      return JsonPath.<Number>read(answer, "$.seconds").doubleValue();
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private double routeSeconds(User owner, Ship ship) {
    RouteShipEntry entry = new RouteShipEntry(null, null, ship.getId(), null, 0, null, null, null);
    var drive =
        Objects.requireNonNull(
            routeShips.describe(List.of(entry), owner.getId()).getFirst().values().drive());
    return new TravelLegTimes(geometries.current(), TravelConditions.with(List.of(drive.values())))
        .seconds(deskHere, deskThere);
  }

  private @NotNull UUID station(double x) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("JourneyStation");
    object.setType("Manmade");
    object.setStarSystem(SYSTEM);
    object.setHideInStarmap(false);
    object.setPositionX(x);
    object.setPositionY(0.0);
    object.setPositionZ(0.0);
    return committed.place(objects.saveAndFlush(object).getId());
  }

  private @NotNull UUID terminalAt(@NotNull UUID station) {
    Terminal terminal = new Terminal();
    terminal.setName("Journey terminal");
    terminal.setStarSystemName(SYSTEM);
    UUID id = committed.terminal(terminals.saveAndFlush(terminal).getId());
    jdbc.update("UPDATE terminal SET starmap_object_id = ? WHERE id = ?", station, id);
    return id;
  }
}
