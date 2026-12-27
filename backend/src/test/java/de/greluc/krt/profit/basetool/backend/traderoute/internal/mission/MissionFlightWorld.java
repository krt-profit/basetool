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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A committed mission whose unit "Alpha" flies one route: its manager, the unit's pilot and a
 * member who only reads.
 */
public final class MissionFlightWorld {

  public final CommittedTradeMarket market;
  public final UUID missionId;
  final UUID unitId;
  public final UUID routeId;
  public final JobOwner manager;
  public final JobOwner pilot;
  public final JobOwner reader;

  private final UUID hauler;
  private final ApplicationContext context;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transaction;

  public MissionFlightWorld(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    this.context = context;
    this.jdbc = context.getBean(JdbcTemplate.class);
    this.transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    market = new CommittedTradeMarket(context, committed);
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("Fleet" + UUID.randomUUID()).withCommitted(committed);
    User managing = accounts.member("manager");
    User flying = accounts.member("pilot");
    manager = web(managing.getId());
    pilot = web(flying.getId());
    reader = web(accounts.member("reader").getId());
    hauler = CommittedTradeMarket.hauler(context, committed, 100);
    MissionUnit unit = transaction.execute(_ -> unitOf(managing.getId(), flying.getId()));
    unitId = unit.getId();
    missionId = committed.mission(unit.getMission().getId());
    RouteBase source = new RouteBase(as(manager, () -> ended(manager, newRoute())).id(), 0);
    routeId =
        as(
            manager,
            () ->
                context
                    .getBean(MissionRouteService.class)
                    .add(
                        manager,
                        missionId,
                        new MissionRouteCreateRequest(
                            0L, source, null, null, null, List.of(unitId), "Haul", null, null)));
  }

  @NotNull
  private MissionUnit unitOf(@NotNull UUID managerId, @NotNull UUID pilotId) {
    EntityManager entities = context.getBean(EntityManager.class);
    Mission mission = new Mission();
    mission.setName("Flight");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    mission.addManager(entities.find(User.class, managerId));
    entities.persist(mission);
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName("Alpha");
    unit.setShipType(entities.find(ShipType.class, hauler));
    entities.persist(unit);
    joinCrew(unit, pilotId);
    entities.flush();
    return unit;
  }

  private void joinCrew(@NotNull MissionUnit unit, @NotNull UUID memberId) {
    EntityManager entities = context.getBean(EntityManager.class);
    MissionParticipant participant = new MissionParticipant();
    participant.setMission(unit.getMission());
    participant.setUser(entities.find(User.class, memberId));
    entities.persist(participant);
    MissionCrew crew = new MissionCrew();
    crew.setMissionUnit(unit);
    crew.setParticipant(participant);
    entities.persist(crew);
  }

  /** Puts another member into the unit's crew, who owns none of its ships. */
  @NotNull
  JobOwner crewMate(@NotNull CommittedRows committed) {
    UUID mate =
        HangarFixtures.of(context)
            .withTag("Mate" + UUID.randomUUID())
            .withCommitted(committed)
            .member("mate")
            .getId();
    transaction.executeWithoutResult(
        _ -> joinCrew(context.getBean(EntityManager.class).find(MissionUnit.class, unitId), mate));
    return web(mate);
  }

  @NotNull
  static JobOwner web(@NotNull UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }

  /** Runs a call signed in as a member. */
  public static <T> T as(@NotNull JobOwner member, @NotNull Supplier<T> call) {
    return as(member, call, Roles.KRT_MEMBER);
  }

  /** Runs a call signed in as a member with some roles, and restores who was signed in before. */
  public static <T> T as(
      @NotNull JobOwner member, @NotNull Supplier<T> call, @NotNull String... roles) {
    Instant now = Instant.now();
    Jwt token =
        new Jwt(
            "t",
            now,
            now.plusSeconds(60),
            Map.of("alg", "none"),
            Map.of("sub", member.memberId().toString()));
    SecurityContext before = SecurityContextHolder.getContext();
    SecurityContextHolder.setContext(
        new SecurityContextImpl(
            new JwtAuthenticationToken(
                token,
                Arrays.stream(roles)
                    .map(role -> new SimpleGrantedAuthority(Roles.authority(role)))
                    .toList())));
    try {
      return call.get();
    } finally {
      SecurityContextHolder.setContext(before);
    }
  }

  /**
   * Lets the unit fly a ship of its type from the pilot's hangar, whose loadout brings a drive.
   *
   * @param drives commits the slot and the loadout
   * @param drive the drive, or {@code null} to leave the slot empty
   */
  void flyPilotsShip(@NotNull FittedDrives drives, @Nullable UUID drive) {
    drives.slotIn(hauler);
    changePilotsShip(drives, drive);
  }

  /**
   * Gives the unit another ship from the pilot's hangar, whose loadout brings a drive.
   *
   * @param drives commits the loadout
   * @param drive the drive, or {@code null} to leave the slot empty
   */
  void changePilotsShip(@NotNull FittedDrives drives, @Nullable UUID drive) {
    UUID ship =
        HangarFixtures.of(context)
            .ship(
                context.getBean(UserRepository.class).findById(pilot.memberId()).orElseThrow(),
                context.getBean(ShipTypeRepository.class).findById(hauler).orElseThrow())
            .getId();
    drives.fit(ship, drive);
    market.publish();
    jdbc.update("UPDATE mission_unit SET ship_id = ? WHERE id = ?", ship, unitId);
  }

  /**
   * Computes the route for the unit's ship and stores the plan with it.
   *
   * @param chosenDrive the drive the manager picks, or {@code null} for the ship's own
   */
  void storePlan(@Nullable UUID chosenDrive) {
    UUID job = plan(chosenDrive);
    as(
        manager,
        () -> {
          context
              .getBean(MissionRouteService.class)
              .replaceContent(
                  manager,
                  missionId,
                  routeId,
                  new MissionRouteContentRequest(new RouteBase(job, 0), 0L, List.of(unitId), null));
          return true;
        });
  }

  /**
   * Computes the route for the unit's ship.
   *
   * @param chosenDrive the drive the manager picks, or {@code null} for the ship's own
   * @return the job, which is completed
   */
  @NotNull
  UUID plan(@Nullable UUID chosenDrive) {
    RouteJobs jobs = context.getBean(RouteJobs.class);
    MissionRoutePlanRequest fleet =
        new MissionRoutePlanRequest(
            List.of(new MissionFleetEntry(unitId, null, 0, chosenDrive)), null);
    UUID job =
        as(
            manager,
            () ->
                context
                    .getBean(MissionRouteJobs.class)
                    .plan(manager, missionId, routeId, fleet)
                    .id());
    as(
        manager,
        () ->
            Awaitility.await()
                .pollInSameThread()
                .until(
                    () -> jobs.read(job, manager).status(),
                    status -> status == RouteJobStatus.COMPLETED));
    return job;
  }

  /** Takes the pilot off the unit's crew. */
  void dismissPilot() {
    jdbc.update("DELETE FROM mission_crew WHERE mission_ship_id = ?", unitId);
  }

  /** Asks for the cargo between two terminals. */
  @NotNull
  RouteEdit newRoute() {
    return newRoute(market.a, market.c);
  }

  /** Asks for the cargo of a route with a stop between them. */
  @NotNull
  RouteEdit newRouteOverB() {
    return newRoute(market.a, market.b, market.c);
  }

  @NotNull
  private RouteEdit newRoute(@NotNull UUID... terminals) {
    return new RouteEdit(
        null,
        JobsForSaving.REQUEST.withShips(
            List.of(new RouteShipEntry(hauler, null, null, null, 0, null, null, null))),
        stops(terminals),
        null,
        null);
  }

  /** Runs an edit to its end. */
  @NotNull
  RouteJob ended(@NotNull JobOwner owner, @NotNull RouteEdit edit) {
    UUID job =
        context
            .getBean(RouteEdits.class)
            .replan(new RouteReplanRequest(edit, null, null), owner, null)
            .id();
    return Awaitility.await()
        .pollInSameThread()
        .until(
            () -> context.getBean(RouteJobs.class).read(job, owner),
            read -> read.status().isEnded());
  }

  @NotNull
  static List<RouteEditStop> stops(@NotNull UUID... terminals) {
    return Arrays.stream(terminals).map(terminal -> new RouteEditStop(terminal, null)).toList();
  }

  /** Reads what the mission's audit log says about flights, the oldest first. */
  @NotNull
  public List<Audited> audited() {
    return jdbc.query(
        """
        SELECT event_type, actor_user_id, details FROM audit_event
        WHERE subject_id = ? AND event_type LIKE 'MISSION_FLIGHT%' ORDER BY occurred_at, id
        """,
        (row, _) ->
            new Audited(
                row.getString("event_type"),
                row.getObject("actor_user_id", UUID.class),
                row.getString("details")),
        missionId);
  }

  /** Removes the audit rows, which refer to nothing. */
  public void close() {
    jdbc.update("DELETE FROM audit_event WHERE subject_id = ?", missionId);
  }

  /** One row of the audit log. */
  public record Audited(@NotNull String type, UUID actor, @NotNull String details) {}
}
