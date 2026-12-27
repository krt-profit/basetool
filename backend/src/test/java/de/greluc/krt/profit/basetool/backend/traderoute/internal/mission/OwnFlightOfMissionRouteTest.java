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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCaller;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeFlightService;
import de.greluc.krt.profit.basetool.backend.privacy.api.DataExportService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightHistory;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.TestingAuthenticationToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * A member's own flight of a mission route with a chosen drive says nowhere which drive the ship of
 * the other member brings (REQ-TRADE-104).
 */
@SpringBootTest
class OwnFlightOfMissionRouteTest {

  @Autowired private ApplicationContext context;
  @Autowired private MissionRouteJobs missionJobs;
  @Autowired private RouteJobs jobs;
  @Autowired private FlightStarting starting;
  @Autowired private FlightChanges changes;
  @Autowired private FlightEnding ending;
  @Autowired private FlightHistory history;
  @Autowired private SavedRouteService saved;
  @Autowired private ExchangeTradeFlightService exchange;
  @Autowired private DataExportService exports;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final String ownName = "Own drive " + UUID.randomUUID();
  private MissionFlightWorld world;
  private UUID own;
  private UUID chosen;

  @BeforeEach
  void setUp() {
    world = new MissionFlightWorld(context, committed);
    FittedDrives drives = new FittedDrives(context, committed);
    own = drives.drive(ownName, TestDrives.TS_2);
    chosen = drives.drive("Chosen drive " + UUID.randomUUID(), TestDrives.BEACON);
    world.flyPilotsShip(drives, own);
  }

  @AfterEach
  void forgetTheAudit() {
    world.close();
  }

  @Test
  void anOutsidersFlightOfACopySaysNothing() {
    world.storePlan(chosen);

    saysNothing(world.reader, copyFor(world.reader));
  }

  @Test
  void aManagersFlightOfACopySaysNothing() {
    world.storePlan(chosen);

    saysNothing(world.manager, copyFor(world.manager));
  }

  @Test
  void aManagersFlightOfAnotherPlanSaysNothing() {
    saysNothing(world.manager, world.plan(chosen));
  }

  @Test
  void aManagersFlightSaysOnlyThatAFactoryDriveIsAssumed() {
    world.changePilotsShip(new FittedDrives(context, committed), null);
    UUID plan = world.plan(null);
    assertThat(told(world.manager, () -> jobs.read(plan, world.manager)))
        .contains(DriveEstimate.EMPTY_LOADOUT_SLOT.name());

    MemberFlight flight = start(world.manager, plan);

    assertThat(json.writeValueAsString(flight.request().ships()))
        .contains(DriveEstimate.FACTORY_DRIVE_ASSUMED.name())
        .doesNotContain(DriveEstimate.EMPTY_LOADOUT_SLOT.name());
    assertThat(json.writeValueAsString(flight.ships()))
        .contains(DriveEstimate.FACTORY_DRIVE_ASSUMED.name())
        .doesNotContain(DriveEstimate.EMPTY_LOADOUT_SLOT.name());
  }

  @Test
  void anOutsiderFliesNoRouteThatWasOnlyOpened() {
    world.storePlan(chosen);
    UUID opened =
        ended(
            world.reader,
            () -> missionJobs.open(world.reader, world.missionId, world.routeId).id());

    assertThatThrownBy(() -> start(world.reader, opened))
        .isInstanceOf(TradeRouteProblemException.class);
  }

  private void saysNothing(@NotNull JobOwner member, @NotNull UUID job) {
    Map<String, String> told = new LinkedHashMap<>();
    MemberFlight flight = start(member, job);
    told.put("start", json.writeValueAsString(flight));
    told.put("flight", told(member, () -> changes.show(member.memberId())));
    told.put("exchange", told(member, () -> exchange.read(client(member), rights())));
    told.put("export of the flight", told(member, () -> exports.export(member.memberId())));
    UUID copy =
        as(
            member,
            () ->
                saved
                    .save(
                        member,
                        new SavedRouteCreateRequest(
                            new RouteBase(null, null, flight.id(), flight.routeCounter()),
                            "Copy",
                            null,
                            null))
                    .id());
    told.put("saved route", told(member, () -> saved.content(member.memberId(), copy)));
    UUID entry = as(member, () -> ending.abandon(member, flight.id(), flight.routeCounter()));
    told.put("history lines", told(member, () -> history.list(member.memberId())));
    told.put("ended flight", told(member, () -> history.show(member.memberId(), entry)));
    told.put("exchange history", told(member, () -> exchange.history(client(member), rights())));
    UUID again = ended(member, () -> history.planAgain(member, entry).id());
    told.put("planned again", told(member, () -> jobs.read(again, member)));
    UUID kept =
        as(member, () -> history.save(member, entry, new SavedRouteLabel("Kept", null)).id());
    told.put("saved ended flight", told(member, () -> saved.content(member.memberId(), kept)));
    told.put("export of the history", told(member, () -> exports.export(member.memberId())));

    assertThat(told.get("flight")).contains(chosen.toString());
    assertThat(
            told.entrySet().stream()
                .filter(answer ->
                    answer.getValue().contains(own.toString())
                        || answer.getValue().contains(ownName))
                .map(Map.Entry::getKey))
        .isEmpty();
  }

  @NotNull
  private UUID copyFor(@NotNull JobOwner member) {
    return ended(member, () -> missionJobs.copy(member, world.missionId, world.routeId).id());
  }

  @NotNull
  private UUID ended(@NotNull JobOwner member, @NotNull Supplier<UUID> start) {
    UUID job = as(member, start);
    RouteJob read =
        Awaitility.await()
            .pollInSameThread()
            .until(() -> as(member, () -> jobs.read(job, member)), now -> now.status().isEnded());
    return read.id();
  }

  @NotNull
  private MemberFlight start(@NotNull JobOwner member, @NotNull UUID job) {
    return as(
        member,
        () ->
            starting.start(
                FlightWriter.of(member),
                new FlightStartRequest(
                    UUID.randomUUID(), job, 0, FlightSourceKind.COMPUTED, null, null, null, null)));
  }

  @NotNull
  private static ExchangeCaller client(@NotNull JobOwner member) {
    return new ExchangeCaller(member.memberId(), "client", "key");
  }

  @NotNull
  private static TestingAuthenticationToken rights() {
    return new TestingAuthenticationToken("client", "");
  }

  @NotNull
  private String told(@NotNull JobOwner member, @NotNull Supplier<Object> call) {
    return json.writeValueAsString(as(member, call));
  }
}
