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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarProblemCode;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarFittedResetService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarShipOriginService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionStructureService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Holds a ship while a write that needs it is sent: the write is refused before the page gives up
 * and stores nothing once the ship is free (REQ-HANGAR-036).
 */
@SpringBootTest
class BusyShipRefusalTest {

  /** The frontend's socket read timeout, after which the page shows a failure. */
  private static final Duration PAGE_GIVES_UP = Duration.ofSeconds(3);

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MissionRepository missions;
  @Autowired private MissionStructureService structure;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutTakeOverService takeOver;
  @Autowired private HangarService hangarService;
  @Autowired private HangarShipOriginService origins;
  @Autowired private HangarFittedResetService fittedReset;
  @Autowired private LocationRepository locations;

  /** Removes the members with their ships and loadouts, the ship type and the mission. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;
  private ShipType type;
  private User member;
  private UUID ship;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context).withTag("BusyShip" + UUID.randomUUID()).withCommitted(committed);
    type =
        transactions.execute(
            _ -> LoadoutFixtures.of(context).withPorts(hangar.shipType("Gladius", true)));
    member = hangar.user("member");
    ship = hangar.ship(member, type, held -> held.setFitted(true)).getId();
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void aUnitWithABusyShip_isRefused_andIsNotAddedLater() throws Exception {
    Mission mission = new Mission();
    mission.setName("Busy ship");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(member);
    mission.addParticipant(participant);
    UUID missionId = committed.mission(missions.saveAndFlush(mission).getId());

    Throwable refusal =
        refusalWhileTheShipIsHeld(() ->
            structure.addUnitToMission(missionId, "Alpha", null, ship, false, null, null, null));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM mission_unit WHERE mission_id = ?", Long.class, missionId))
        .isZero();
    assertBusy(refusal);
  }

  @Test
  void aSharedLoadoutForABusyShip_isRefused_andIsNotTakenOverLater() throws Exception {
    User owner = hangar.user("owner");
    UUID shared =
        loadouts
            .create(
                owner.getId(),
                hangar.ship(owner, type).getId(),
                new LoadoutCreateRequest("Escort", null))
            .id();
    String code = sharing.share(owner.getId(), shared).code();

    Throwable refusal =
        refusalWhileTheShipIsHeld(() ->
            takeOver.takeOver(member.getId(), new LoadoutTakeOverRequest(code, ship, "Escort")));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM ship_loadout WHERE ship_id = ?", Long.class, ship))
        .isZero();
    assertBusy(refusal);
  }

  @Test
  void theHomeLocationOfABusyShip_isRefused_andIsNotSetLater() throws Exception {
    Location home = TestPlaces.onOwnObject(new Location(), jdbc);
    home.setName("Busy home " + UUID.randomUUID());
    home.setHomeLocation(true);
    UUID location = committed.place(locations.saveAndFlush(home).getId());

    Throwable refusal =
        refusalWhileTheShipIsHeld(
            () -> hangarService.setHomeLocationForMyShips(member.getId(), location));

    assertThat(jdbc.queryForObject("SELECT location_id FROM ship WHERE id = ?", UUID.class, ship))
        .isNull();
    assertBusy(refusal);
  }

  @Test
  void aBulkChangeOfABusyShip_isRefused_andIsNotMadeLater() throws Exception {
    String before = origin();

    Throwable refusal =
        refusalWhileTheShipIsHeld(
            () -> origins.bulkChangeOrigin(member.getId(), List.of(ship), ShipOrigin.IN_GAME));

    assertThat(origin()).isEqualTo(before);
    assertBusy(refusal);
  }

  @Test
  void aFittedResetOfABusyShip_isRefused_andIsNotMadeLater() throws Exception {
    Throwable refusal =
        refusalWhileTheShipIsHeld(() -> {
          fittedReset.resetAllFittedStatus();
          return null;
        });

    assertThat(jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, ship))
        .isTrue();
    assertBusy(refusal);
  }

  /**
   * Sends a write while another transaction holds the ship, waits as long as the page does, then
   * frees the ship and lets a write that still waits end.
   *
   * @param write the write, which opens its own transaction
   * @return what the page got: the refusal, or a timeout when there was no answer in time
   * @throws Exception when the ship could not be held
   */
  private Throwable refusalWhileTheShipIsHeld(@NotNull Supplier<?> write) throws Exception {
    LockRace.Held<?> holder =
        race.hold(
            null, () -> jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", ship));
    Future<?> sent = race.start(LockRace.Caller.of(member.getId(), Roles.ADMIN), write);
    Throwable answer =
        catchThrowable(() -> sent.get(PAGE_GIVES_UP.toMillis(), TimeUnit.MILLISECONDS));
    holder.commit();
    catchThrowable(() -> LockRace.finish(sent));
    return answer;
  }

  private static void assertBusy(@NotNull Throwable refusal) {
    assertThat(refusal).isInstanceOf(ExecutionException.class);
    assertThat(refusal.getCause())
        .isInstanceOfSatisfying(
            DomainProblem.class,
            problem ->
                assertThat(problem.code()).isEqualTo(HangarProblemCode.HANGAR_LOANERS_BUSY.code()));
  }

  private String origin() {
    return jdbc.queryForObject("SELECT origin FROM ship WHERE id = ?", String.class, ship);
  }
}
