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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingReset;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The aggregates of a rated stop on every page that shows one: the ratings, the choices, a job and
 * the stored copies in a saved, a unit and a mission route, a flight and its history
 * (REQ-TRADE-125).
 */
@SpringBootTest
class RatingDisclosureIntegrationTest {

  private static final String TOOL = "/api/v1/trade-routes";
  private static final int HIGH = 4;
  private static final int LESS = 50;

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private MissionRouteService routes;
  @Autowired private SavedRouteService savedRoutes;
  @Autowired private UnitRouteService unitRoutes;
  @Autowired private MissionFlights missionFlights;
  @Autowired private FlightStarting starting;
  @Autowired private FlightEnding ending;
  @Autowired private StopRatingService ratings;
  @Autowired private StopRatingReset reset;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JsonMapper json;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private RouteToolSwitchRow tool;
  private MissionFlightWorld world;
  private HangarFixtures accounts;
  private List<RatingObject> rated;
  private UUID leaving;
  private UUID staying;
  private List<String> copies;
  private final List<UUID> audited = new ArrayList<>();

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    tool = new RouteToolSwitchRow(jdbc);
    settings.putSettingValue(RouteToolSwitchRow.KEY, "true");
    world = new MissionFlightWorld(context, committed);
    audited.addAll(List.of(world.market.station, world.market.a));
    accounts =
        HangarFixtures.of(context).withTag("Rated" + UUID.randomUUID()).withCommitted(committed);
    leaving = accounts.member("leaving").getId();
    staying = accounts.member("staying").getId();
    RatingObject stock =
        RatingObject.availability(world.market.a, world.market.ore, TradeSide.PURCHASE);
    rated =
        List.of(
            RatingObject.danger(world.market.station), RatingObject.bugs(world.market.a), stock);
  }

  /** Rates terminal A with some members, the leaving one among them, and stores a route over it. */
  private void rateAndStore(int members) {
    List<UUID> reporters = new ArrayList<>(List.of(leaving, staying));
    while (reporters.size() < members) {
      reporters.add(accounts.member("further" + reporters.size()).getId());
    }
    for (UUID member : reporters) {
      ratings.report(member, new StopRatingRequest(rated.getFirst(), HIGH));
      ratings.report(member, new StopRatingRequest(rated.get(1), HIGH));
      ratings.report(member, new StopRatingRequest(rated.getLast(), LESS));
    }
    aged("2 hours", reporters.toArray(UUID[]::new));
    world.market.publish();
    copies = storedCopies();
  }

  @AfterEach
  void switchOff() {
    tool.restore();
    world.close();
    audited.forEach(
        subject -> jdbc.update("DELETE FROM audit_event WHERE subject_id = ?", subject));
  }

  @Test
  void withEnoughMembersEveryPageShowsTheAggregatesWithoutADistribution() throws Exception {
    rateAndStore(3);

    for (String copy : copies) {
      assertThat(shownBy(copy, world.manager, Roles.KRT_MEMBER))
          .as(copy)
          .containsExactlyInAnyOrder(RatingScale.values());
    }
    assertThat(shownBy(ratingsPage(), world.reader, Roles.KRT_MEMBER))
        .containsExactlyInAnyOrder(RatingScale.values());
    assertThat(shownBy(TOOL + "/choices", world.reader, Roles.KRT_MEMBER))
        .containsExactlyInAnyOrder(RatingScale.DANGER, RatingScale.BUGS);
    for (String page : everyPage()) {
      assertThat(spreadBy(page, Roles.KRT_MEMBER)).as(page).isEmpty();
      assertThat(spreadBy(page, Roles.ADMIN)).as(page).isEmpty();
    }
  }

  @Test
  void theDistributionIsShownFromFiveMembersOnAndLeavesBeforeTheValue() throws Exception {
    rateAndStore(5);
    for (String page : everyPage()) {
      assertThat(spreadBy(page, Roles.KRT_MEMBER))
          .as(page)
          .isNotEmpty()
          .isEqualTo(shownBy(page, world.manager, Roles.KRT_MEMBER));
    }

    lose(Loss.DELETION);

    for (String page : everyPage()) {
      assertThat(shownBy(page, world.manager, Roles.KRT_MEMBER)).as(page).isNotEmpty();
      assertThat(spreadBy(page, Roles.KRT_MEMBER)).as(page).isEmpty();
      assertThat(spreadBy(page, Roles.ADMIN)).as(page).isEmpty();
    }
  }

  @ParameterizedTest
  @EnumSource(Loss.class)
  void withOneMemberLessNoPageShowsThemToAnybody(@NotNull Loss loss) throws Exception {
    rateAndStore(3);
    lose(loss);

    for (String copy : copies) {
      assertThat(shownBy(copy, world.manager, Roles.KRT_MEMBER)).as(copy).isEmpty();
      assertThat(shownBy(copy, world.manager, Roles.ADMIN)).as(copy).isEmpty();
    }
    for (String page : List.of(ratingsPage(), TOOL + "/choices")) {
      assertThat(shownBy(page, world.reader, Roles.KRT_MEMBER)).as(page).isEmpty();
      assertThat(shownBy(page, world.reader, Roles.ADMIN)).as(page).isEmpty();
    }
  }

  @Test
  void aMemberStillReadsTheirOwnReports() throws Exception {
    rateAndStore(3);
    lose(Loss.DELETION);
    JobOwner reporter = MissionFlightWorld.web(staying);

    assertThat(read(ratingsPage(), reporter, Roles.KRT_MEMBER).path("own")).hasSize(rated.size());
    assertThat(read(TOOL + "/ratings/mine", reporter, Roles.KRT_MEMBER)).hasSize(rated.size());
    assertThat(shownBy(ratingsPage(), reporter, Roles.KRT_MEMBER)).isEmpty();
  }

  private void lose(@NotNull Loss loss) {
    switch (loss) {
      case DELETION -> ratings.own(leaving).forEach(report -> ratings.delete(leaving, report.id()));
      case RESET -> rated.forEach(reset::reset);
      case EXPIRY -> aged("200 days", leaving);
      case ACCOUNT_DELETION -> {
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", leaving);
        jdbc.update("DELETE FROM app_user WHERE id = ?", leaving);
      }
    }
  }

  private void aged(@NotNull String by, @NotNull UUID... members) {
    for (UUID member : members) {
      jdbc.update(
          "UPDATE trade_route_stop_rating SET reported_at = reported_at - CAST(? AS interval)"
              + " WHERE user_id = ?",
          by,
          member);
    }
  }

  /** Stores a route over the rated stop wherever a member finds it again. */
  @NotNull
  private List<String> storedCopies() {
    RouteBase computed =
        new RouteBase(
            as(world.manager, () -> world.ended(world.manager, world.newRoute())).id(), 0);
    UUID route =
        as(
            world.manager,
            () ->
                routes.add(
                    world.manager,
                    world.missionId,
                    new MissionRouteCreateRequest(
                        1L,
                        computed,
                        null,
                        null,
                        null,
                        List.of(world.unitId),
                        "Rated",
                        null,
                        null)));
    final UUID missionEntry = abandoned(missionFlight(route));
    missionFlight(route);
    final UUID entry = abandoned(ownFlight(computed));
    ownFlight(computed);
    final UUID saved = savedRoute(computed);
    final UUID listed = unitRoute(computed);
    audited.addAll(List.of(saved, listed));
    String mission = "/api/v1/missions/" + world.missionId + "/trade-routes/" + route;
    return List.of(
        TOOL + "/jobs/" + computed.jobId(),
        TOOL + "/saved/" + saved,
        TOOL + "/unit/" + listed,
        TOOL + "/flight",
        TOOL + "/flight-history/" + entry,
        mission,
        mission + "/flight",
        mission + "/flights/" + missionEntry);
  }

  @NotNull
  private UUID savedRoute(@NotNull RouteBase computed) {
    return as(
        world.manager,
        () ->
            savedRoutes
                .save(world.manager, new SavedRouteCreateRequest(computed, "Rated", null, null))
                .id());
  }

  @NotNull
  private UUID unitRoute(@NotNull RouteBase computed) {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    UUID unit =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(
                    context.getBean(SquadronRepository.class), "Rated " + tag, "R" + tag, null)
                .getId());
    OrgUnitFixtures.persistedMembership(
        context.getBean(OrgUnitMembershipRepository.class),
        context.getBean(UserRepository.class).findById(world.manager.memberId()).orElseThrow(),
        unit);
    return as(
        world.manager,
        () ->
            unitRoutes
                .add(
                    world.manager,
                    new UnitRouteCreateRequest(unit, computed, null, "Rated", null, null))
                .id());
  }

  @NotNull
  private MemberFlight missionFlight(@NotNull UUID route) {
    return as(
        world.manager,
        () -> missionFlights.start(world.manager, world.missionId, route, UUID.randomUUID()));
  }

  @NotNull
  private MemberFlight ownFlight(@NotNull RouteBase computed) {
    return as(
        world.manager,
        () ->
            starting.start(
                FlightWriter.of(world.manager),
                new FlightStartRequest(
                    UUID.randomUUID(),
                    computed.jobId(),
                    computed.routeIndex(),
                    FlightSourceKind.COMPUTED,
                    null,
                    null,
                    null,
                    null)));
  }

  @NotNull
  private UUID abandoned(@NotNull MemberFlight flight) {
    return as(
        world.manager, () -> ending.abandon(world.manager, flight.id(), flight.routeCounter()));
  }

  @NotNull
  private String ratingsPage() {
    return TOOL + "/ratings?terminalId=" + world.market.a;
  }

  @NotNull
  private List<String> everyPage() {
    return Stream.concat(copies.stream(), Stream.of(ratingsPage(), TOOL + "/choices")).toList();
  }

  /** Reads of which scales an answer holds an aggregate about the rated stop. */
  @NotNull
  private Set<RatingScale> shownBy(
      @NotNull String path, @NotNull JobOwner member, @NotNull String role) throws Exception {
    return scalesIn(read(path, member, role), _ -> true);
  }

  /** Reads of which scales an answer holds the distribution of such an aggregate. */
  @NotNull
  private Set<RatingScale> spreadBy(@NotNull String path, @NotNull String role) throws Exception {
    return scalesIn(
        read(path, world.manager, role), rating -> !rating.path("distribution").isNull());
  }

  @NotNull
  private Set<RatingScale> scalesIn(@NotNull JsonNode answer, @NotNull Predicate<JsonNode> wanted) {
    Set<RatingScale> scales = EnumSet.noneOf(RatingScale.class);
    answer.findParents("members").stream()
        .filter(wanted)
        .map(rating -> rating.path("object"))
        .filter(this::isAboutTheRatedStop)
        .forEach(object -> scales.add(RatingScale.valueOf(object.path("scale").asString())));
    return scales;
  }

  private boolean isAboutTheRatedStop(@NotNull JsonNode object) {
    return Stream.of("placeId", "terminalId")
        .map(id -> object.path(id).asString(""))
        .anyMatch(id ->
            id.equals(world.market.station.toString()) || id.equals(world.market.a.toString()));
  }

  @NotNull
  private JsonNode read(@NotNull String path, @NotNull JobOwner member, @NotNull String role)
      throws Exception {
    return json.readTree(
        mockMvc
            .perform(
                get(path)
                    .with(
                        jwt()
                            .jwt(token -> token.subject(member.memberId().toString()))
                            .authorities(new SimpleGrantedAuthority(Roles.authority(role)))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  /** How an object loses a reporting member. */
  private enum Loss {
    DELETION,
    RESET,
    EXPIRY,
    ACCOUNT_DELETION
  }
}
