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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteSummary;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Neither an account merge nor an account deletion and a write that starts, ends or saves a flight
 * wait for each other (REQ-SEC-046).
 */
@SpringBootTest
class FlightAccountLocksTest {

  private static final String ACCOUNT = "SELECT id FROM app_user WHERE id = ? FOR UPDATE";
  private static final String FLIGHT =
      "SELECT id FROM trade_route_flight WHERE user_id = ? FOR UPDATE";
  private static final String DONE = "done";
  private static final String GONE = "gone";

  @Autowired private ApplicationContext context;
  @Autowired private UserAccountMergeService merges;
  @Autowired private UserDeletionService deletions;
  @Autowired private FlightStarting starting;
  @Autowired private FlightEnding ending;
  @Autowired private SavedRouteService saved;
  @Autowired private UnitRouteService units;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private UserRepository users;
  @Autowired private RoleRepository roles;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld world;
  private MemberFlight flight;
  private UUID admin;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    jdbc.update("UPDATE app_user SET in_keycloak = false WHERE id = ?", world.member());
    flight = world.flying(world.market.a, world.market.c);
    admin =
        world
            .hangar
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
  }

  @Test
  void aMergeAndTheEndOfAFlight() {
    UUID surviving = outsideKeycloak("surviving");

    List<String> ends = together(merging(surviving), () -> ended(flight));

    assertThat(ends).containsExactly(DONE, TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT.name());
    assertThat(flightsOf(surviving)).isEqualTo(1);
  }

  @Test
  void aMergeAndTheStartOfAFlight() {
    UUID surviving = outsideKeycloak("surviving");
    UUID job = world.planned(world.request(null), world.market.a, world.market.b).id();

    List<String> ends = together(merging(surviving), () -> started(job));

    assertThat(ends).containsExactly(DONE, DONE);
    assertThat(flightsOf(surviving)).isEqualTo(1);
  }

  @Test
  void aDeletionAndTheEndOfAFlight() {
    List<String> ends =
        together(
            () -> {
              deletions.deleteUser(world.member());
              return DONE;
            },
            () -> ended(flight));

    assertThat(ends).containsExactly(DONE, TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT.name());
    assertThat(flightsOf(world.member())).isZero();
  }

  @Test
  void aMergeAndASavedRouteReplacedFromTheFlight() {
    SavedRouteSummary route = savedRoute();
    UUID surviving = outsideKeycloak("surviving");

    List<String> ends = togetherOnTheFlight(merging(surviving), () -> replaced(route));

    assertThat(ends).containsExactly(DONE, GONE);
    assertThat(savedRoutesOf(surviving)).isEqualTo(1);
    assertThat(flightsOf(surviving)).isEqualTo(1);
  }

  @Test
  void aDeletionAndASavedRouteReplacedFromTheFlight() {
    SavedRouteSummary route = savedRoute();

    List<String> ends =
        togetherOnTheFlight(
            () -> {
              deletions.deleteUser(world.member());
              return DONE;
            },
            () -> replaced(route));

    assertThat(ends).containsExactly(DONE, GONE);
    assertThat(savedRoutesOf(world.member())).isZero();
    assertThat(flightsOf(world.member())).isZero();
  }

  @Test
  void aMergeAndAUnitRouteReplacedFromTheFlight() {
    UnitRouteSummary route = unitRoute();
    UUID surviving = outsideKeycloak("surviving");

    List<String> ends = togetherOnTheFlight(merging(surviving), () -> replaced(route));

    assertThat(ends).containsExactly(DONE, GONE);
    assertThat(contributorOf(route)).isEqualTo(surviving);
    assertThat(flightsOf(surviving)).isEqualTo(1);
  }

  @Test
  void aDeletionAndAUnitRouteReplacedFromTheFlight() {
    UnitRouteSummary route = unitRoute();

    List<String> ends =
        togetherOnTheFlight(
            () -> {
              deletions.deleteUser(world.member());
              return DONE;
            },
            () -> replaced(route));

    assertThat(ends).containsExactly(DONE, GONE);
    assertThat(contributorOf(route)).isNull();
    assertThat(flightsOf(world.member())).isZero();
  }

  /** Lets the first call wait for the flight before the second one starts. */
  @NotNull
  private List<String> togetherOnTheFlight(
      @NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), FLIGHT, world.member());
  }

  @NotNull
  private SavedRouteSummary savedRoute() {
    UUID job = world.planned(world.request(null), world.market.a, world.market.b).id();
    return saved.save(
        world.owner, new SavedRouteCreateRequest(new RouteBase(job, 0), "Kept", null, null));
  }

  @NotNull
  private String replaced(@NotNull SavedRouteSummary route) {
    try {
      saved.replaceContent(
          world.owner,
          route.id(),
          new SavedRouteContentRequest(FlightWorld.baseOf(flight), route.contentVersion(), null));
      return DONE;
    } catch (NotFoundException _) {
      return GONE;
    }
  }

  /** Adds a route to the list of a committed unit the member belongs to. */
  @NotNull
  private UnitRouteSummary unitRoute() {
    String tag = "L" + world.member().toString().substring(0, 8);
    UUID unit =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(squadrons, "Locks " + tag, tag, null).getId());
    User member = users.findById(world.member()).orElseThrow();
    OrgUnitFixtures.persistedMembership(memberships, member, unit);
    UUID job = world.planned(world.request(null), world.market.a, world.market.b).id();
    return signedIn(() ->
        units.add(
            world.owner,
            new UnitRouteCreateRequest(unit, new RouteBase(job, 0), null, "Kept", null, null)));
  }

  @NotNull
  private String replaced(@NotNull UnitRouteSummary route) {
    try {
      signedIn(() ->
          units.replaceContent(
              world.owner,
              route.id(),
              new SavedRouteContentRequest(
                  FlightWorld.baseOf(flight), route.contentVersion(), null)));
      return DONE;
    } catch (NotFoundException | AccessDeniedException _) {
      return GONE;
    }
  }

  private <T> T signedIn(@NotNull Supplier<T> call) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("t")
                    .header("alg", "none")
                    .subject(world.member().toString())
                    .build(),
                List.of(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)))));
    try {
      return call.get();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Nullable
  private UUID contributorOf(@NotNull UnitRouteSummary route) {
    return jdbc.queryForObject(
        "SELECT contributor_id FROM trade_route_unit WHERE id = ?", UUID.class, route.id());
  }

  private long savedRoutesOf(@NotNull UUID member) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_saved WHERE user_id = ?", Long.class, member);
    return count == null ? 0 : count;
  }

  /** Lets the first call wait for the account row before the second one starts. */
  @NotNull
  private List<String> together(@NotNull Callable<String> first, @NotNull Callable<String> second) {
    return new HeldRows(context).holding(List.of(first, second), ACCOUNT, world.member());
  }

  @NotNull
  private Callable<String> merging(@NotNull UUID surviving) {
    return () -> {
      merges.merge(world.member(), surviving, admin);
      return DONE;
    };
  }

  @NotNull
  private String ended(@NotNull MemberFlight seen) {
    try {
      ending.abandon(world.owner, seen.id(), seen.routeCounter());
      return DONE;
    } catch (TradeRouteProblemException e) {
      return e.getProblemCode().name();
    }
  }

  @NotNull
  private String started(@NotNull UUID job) {
    starting.start(
        world.writer,
        new FlightStartRequest(
            UUID.randomUUID(), job, 0, FlightSourceKind.COMPUTED, null, null, flight.id(), null));
    return DONE;
  }

  @NotNull
  private UUID outsideKeycloak(@NotNull String name) {
    User account = world.hangar.user(name, HangarFixtures.RANKED_OUTSIDE_KEYCLOAK);
    return account.getId();
  }

  private long flightsOf(@NotNull UUID member) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM trade_route_flight WHERE user_id = ?", Long.class, member);
    return count == null ? 0 : count;
  }
}
