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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverview;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MissionRouteOverviews;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The trade routes of a mission (REQ-TRADE-097 to REQ-TRADE-106, REQ-TRADE-172). */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class MissionRoutesControllerTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final long STARTING_CAPITAL = 917_352;
  private static final RouteShipValues HOLD = new RouteShipValues(64, List.of(), false, null);

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private MissionRouteOverviews overviews;
  @Autowired private MissionRepository missions;
  @Autowired private MissionService service;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private AuditEventRepository audits;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  private final RandomRoutes made = new RandomRoutes();
  private MockMvc mockMvc;
  private HangarFixtures accounts;
  private User manager;
  private User reader;
  private ShipType hauler;
  private Mission mission;

  /** The role every caller of a test has. */
  private String role = Roles.KRT_MEMBER;

  /** The unit every caller of a test pinned, null without a pin. */
  @Nullable private UUID pinned;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    settings.putSettingValue("traderoutes.enabled", "true");
    accounts = HangarFixtures.of(context).withTag("Fleet" + UUID.randomUUID());
    manager = accounts.member("manager");
    reader = accounts.member("reader");
    hauler = accounts.shipType("Hauler", true, MissionRoutesControllerTest::carriesCargo);
    mission = mission("Haul");
  }

  @Test
  void theEleventhRouteOfAMissionIsRefused() throws Exception {
    for (int version = 0; version < 10; version++) {
      add(version)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.routesVersion").value(version + 1))
          .andExpect(jsonPath("$.routes", hasSize(version + 1)));
    }

    add(10)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_MISSION_LIMIT_REACHED"));
    list(reader).andExpect(jsonPath("$.routes", hasSize(10)));
  }

  @Test
  void aReaderSeesTheRoutesAndIsRefusedEveryWrite() throws Exception {
    String id = added();

    list(reader)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.manageable").value(false))
        .andExpect(jsonPath("$.frozen").value(false))
        .andExpect(jsonPath("$.routes[0].flies").value(false))
        .andExpect(jsonPath("$.limit").value(10))
        .andExpect(jsonPath("$.routes[0].name").value("Ore"));
    perform(reader, get(path("/" + id)), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plan.stops").isNotEmpty());

    perform(reader, post(path("")), creation(1)).andExpect(status().isForbidden());
    perform(reader, put(path("/order")), order(1, id)).andExpect(status().isForbidden());
    perform(reader, put(path("/" + id + "/label")), label(0)).andExpect(status().isForbidden());
    perform(
            reader,
            put(path("/" + id + "/content")),
            "{\"source\":%s,\"contentVersion\":0}".formatted(json(computed(reader, List.of()))))
        .andExpect(status().isForbidden());
    perform(reader, post(path("/" + id + "/plan")), "{}").andExpect(status().isForbidden());
    perform(reader, post(path("/search")), fleet(unit("Alpha").getId()))
        .andExpect(status().isForbidden());
    perform(reader, delete(path("/" + id)).param("routesVersion", "1"), "")
        .andExpect(status().isForbidden());
  }

  @Test
  void aFlightStartsOnlyWithItsStartId() throws Exception {
    String id = added();
    fly(id, 0, unit("Alpha")).andExpect(status().isOk());
    UUID startId = UUID.randomUUID();
    String flight = path("/" + id + "/flight");

    perform(manager, post(flight), "{}").andExpect(status().isBadRequest());
    perform(manager, get(flight), "").andExpect(status().isNoContent());
    perform(manager, get(path("/" + UUID.randomUUID() + "/flight")), "")
        .andExpect(status().isNotFound());
    perform(manager, post(flight), "{\"startId\":\"" + startId + "\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.startId").value(startId.toString()));
    perform(manager, get(flight), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.startId").value(startId.toString()));
  }

  @ParameterizedTest
  @EnumSource
  void aManagerWhoNoLongerSeesTheMissionIsRefusedAndNothingChanges(ManagingCall call)
      throws Exception {
    String id = added();
    UUID alpha = unit("Alpha").getId();
    makeInternal();
    list(manager).andExpect(status().isForbidden());
    String before = routesOf(mission);

    send(call, id, alpha).andExpect(status().isForbidden());

    entityManager.flush();
    assertThat(routesOf(mission)).isEqualTo(before);
    assertThat(routeEvents()).containsExactly(MissionAuditEventType.MISSION_ROUTE_ADDED);
  }

  @ParameterizedTest
  @EnumSource
  void aManagerWhoSeesTheInternalMissionManagesItsRoutes(ManagingCall call) throws Exception {
    String id = added();
    UUID alpha = unit("Alpha").getId();
    OrgUnitFixtures.persistedMembership(memberships, manager, makeInternal().getId())
        .setRole(MembershipRole.MEMBER);
    entityManager.flush();

    list(manager).andExpect(status().isOk()).andExpect(jsonPath("$.manageable").value(true));
    send(call, id, alpha).andExpect(status().is2xxSuccessful());
  }

  @ParameterizedTest
  @EnumSource
  void anAdminManagesTheRoutesOfAnInternalMissionUnlessPinnedToAnotherUnit(ManagingCall call)
      throws Exception {
    String id = added();
    UUID alpha = unit("Alpha").getId();
    makeInternal();
    String before = routesOf(mission);
    role = Roles.ADMIN;

    pinned =
        OrgUnitFixtures.persistedSquadron(squadrons, "Other " + UUID.randomUUID(), "OTHR", null)
            .getId();
    entityManager.flush();
    send(call, id, alpha).andExpect(status().isForbidden());
    entityManager.flush();
    assertThat(routesOf(mission)).isEqualTo(before);

    pinned = null;
    send(call, id, alpha).andExpect(status().is2xxSuccessful());
  }

  @Test
  void aCopyOfAMembersRouteHoldsNoHangarShipAndNoStartingCapitalButItsStopTimes() throws Exception {
    String computed = "\"source\":" + json(withStartingCapital(HANGAR_SHIP, null));
    String saved =
        created("/api/v1/trade-routes/saved", "{\"name\":\"Mine\"," + computed + "}", "$.id");

    int version = 0;
    for (String source : List.of(computed, "\"savedRouteId\":\"" + saved + "\"")) {
      perform(
              manager,
              post(path("")),
              "{%s,\"name\":\"Ore\",\"routesVersion\":%d}".formatted(source, version))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.routes[%d].fleetSelected".formatted(version)).value(false))
          .andExpect(jsonPath("$.routes[%d].ships[0]".formatted(version)).exists())
          .andExpect(
              jsonPath("$.routes[%d].ships[0].startingCapital".formatted(version)).doesNotExist())
          .andExpect(
              jsonPath("$.routes[%d].stopTimes.stopOverheads.city".formatted(version)).isNumber());
      version++;
    }

    entityManager.flush();
    assertThat(
            jdbc.queryForList(
                "SELECT request::text || ships::text FROM trade_route_mission WHERE mission_id = ?",
                String.class,
                mission.getId()))
        .hasSize(2)
        .allSatisfy(stored ->
            assertThat(stored)
                .contains(hauler.getId().toString())
                .doesNotContain(HANGAR_SHIP.toString(), String.valueOf(STARTING_CAPITAL)));
  }

  @Test
  void aPlanStoredWithoutAFleetHoldsNoStartingCapitalAndOneForAFleetDoes() throws Exception {
    String id = added();
    String content = "{\"source\":%s,\"contentVersion\":%d%s}";
    perform(
            manager,
            put(path("/" + id + "/content")),
            content.formatted(json(withStartingCapital(null, hauler.getId())), 0, ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.ships[0].startingCapital").doesNotExist());

    String fleet = ",\"fleet\":[\"%s\"]".formatted(unit("Alpha").getId());
    perform(
            manager,
            put(path("/" + id + "/content")),
            content.formatted(json(withStartingCapital(null, hauler.getId())), 1, fleet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.ships[0].startingCapital").value(STARTING_CAPITAL));
  }

  @Test
  void aSavedAUnitAndASharedRouteArePulledInAsCopies() throws Exception {
    OrgUnit unit =
        OrgUnitFixtures.persistedSquadron(squadrons, "Pull " + UUID.randomUUID(), "PULL", null);
    OrgUnitFixtures.persistedMembership(memberships, manager, unit.getId())
        .setRole(MembershipRole.MEMBER);
    entityManager.flush();
    String computed = "\"source\":" + json(computed(manager, List.of()));
    String saved =
        created("/api/v1/trade-routes/saved", "{\"name\":\"Mine\"," + computed + "}", "$.id");
    String ofUnit =
        created(
            "/api/v1/trade-routes/unit",
            "{\"owningOrgUnitId\":\"%s\",\"name\":\"Ours\",%s}".formatted(unit.getId(), computed),
            "$.id");
    String code =
        created("/api/v1/trade-routes/shared", "{\"name\":\"Sent\"," + computed + "}", "$.code");

    int version = 0;
    for (String source :
        List.of(
            "\"savedRouteId\":\"" + saved + "\"",
            "\"unitRouteId\":\"" + ofUnit + "\"",
            "\"shareCode\":\"" + code + "\"")) {
      perform(
              manager,
              post(path("")),
              "{%s,\"name\":\"Copy\",\"routesVersion\":%d}".formatted(source, version++))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.routes", hasSize(version)));
    }
    perform(manager, delete("/api/v1/trade-routes/saved/" + saved + "?contentVersion=0"), "")
        .andExpect(status().is2xxSuccessful());
    list(reader).andExpect(jsonPath("$.routes", hasSize(3)));
  }

  @Test
  void openingARouteAndSearchingForTheFleetChangeNothingStored() throws Exception {
    String id = added();
    MissionUnit alpha = unit("Alpha");
    entityManager.flush();
    String before = row(id);

    ended(perform(reader, post(path("/" + id + "/open")), ""), reader);
    ended(perform(manager, post(path("/search")), fleet(alpha.getId())), manager);

    assertThat(row(id)).isEqualTo(before);
    assertThat(routesInTheTable()).isEqualTo(1);
    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CHANGED)).isEmpty();
  }

  @Test
  void aCrewMemberIsToldAndAGuestIsNot() throws Exception {
    String id = added();
    User gunner = accounts.member("gunner");
    MissionUnit alpha = unit("Alpha");
    crew(alpha, participant(gunner, null));
    crew(alpha, participant(null, "Guest"));
    entityManager.flush();
    entityManager.clear();

    perform(
            manager,
            put(path("/" + id + "/content")),
            "{\"source\":%s,\"contentVersion\":0,\"fleet\":[\"%s\"]}"
                .formatted(json(computed(manager, List.of(entry(hauler.getId())))), alpha.getId()))
        .andExpect(status().isOk());

    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CHANGED))
        .singleElement()
        .returns(Set.of(gunner.getId()), NoticeEvent::contextRecipientUserIds);
  }

  @Test
  void aDeletedMissionTakesTheNoticesOfAllItsRoutesBack() throws Exception {
    String first = added();
    String second = JsonPath.read(body(add(1)), "$.routes[1].id");
    entityManager.flush();

    service.deleteMission(mission.getId());

    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CLEARED))
        .extracting(NoticeEvent::entityId)
        .containsExactlyInAnyOrder(UUID.fromString(first), UUID.fromString(second));
  }

  @Test
  void aReorderAndAContentUpdateBothSucceedAndASecondReorderIsStale() throws Exception {
    String first = added();
    String second = JsonPath.read(body(add(1)), "$.routes[1].id");

    perform(manager, put(path("/order")), order(2, second, first))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[*].id", contains(second, first)));
    replace(first, 0, List.of()).andExpect(status().isOk());

    perform(manager, put(path("/order")), order(2, first, second)).andExpect(status().isConflict());
    perform(manager, put(path("/order")), order(3, first)).andExpect(status().isNotFound());
    replace(first, 0, List.of()).andExpect(status().isConflict());
  }

  @Test
  void aRemovedRouteClosesTheGapAndTakesItsNoticesBack() throws Exception {
    String first = added();
    String second = JsonPath.read(body(add(1)), "$.routes[1].id");

    perform(manager, delete(path("/" + first)).param("routesVersion", "2"), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[*].id", contains(second)));

    entityManager.flush();
    assertThat(
            jdbc.queryForObject(
                "SELECT order_index FROM trade_route_mission WHERE id = ?",
                Integer.class,
                UUID.fromString(second)))
        .isZero();
    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CLEARED))
        .extracting(NoticeEvent::entityId)
        .containsExactly(UUID.fromString(first));
  }

  @Test
  void aFleetChangeStoresThePlanAndTellsEachRegisteredParticipantOnce() throws Exception {
    String id = added();
    User owner = accounts.member("owner");
    participate(owner);
    MissionUnit alpha = unit("Alpha", owner);
    MissionUnit bravo = unit("Bravo", owner);
    entityManager.flush();
    entityManager.clear();

    String fleet = "[\"%s\",\"%s\"]".formatted(alpha.getId(), bravo.getId());
    perform(
            manager,
            put(path("/" + id + "/content")),
            "{\"source\":%s,\"contentVersion\":0,\"fleet\":%s}"
                .formatted(json(computed(manager, fleetEntries(alpha, bravo))), fleet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.contentVersion").value(1))
        .andExpect(jsonPath("$.summary.fleetSelected").value(true))
        .andExpect(jsonPath("$.summary.fleetChanged").value(false))
        .andExpect(jsonPath("$.summary.ships[*].unitName", contains("Alpha", "Bravo")));

    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CHANGED))
        .singleElement()
        .returns(Set.of(owner.getId()), NoticeEvent::contextRecipientUserIds);
  }

  @Test
  void aFleetOfAnotherDayIsNotStored() throws Exception {
    String id = added();
    MissionUnit alpha = unit("Alpha");
    RouteBase source = computed(manager, List.of(entry(hauler.getId())));
    alpha.setShipType(accounts.shipType("Other", true, MissionRoutesControllerTest::carriesCargo));
    entityManager.flush();

    perform(
            manager,
            put(path("/" + id + "/content")),
            "{\"source\":%s,\"contentVersion\":0,\"fleet\":[\"%s\"]}"
                .formatted(json(source), alpha.getId()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_FLEET_CHANGED"));
  }

  @Test
  void aDeletedUnitMarksTheRouteAndLeavesThePlan() throws Exception {
    String id = added();
    MissionUnit alpha = unit("Alpha");
    perform(
            manager,
            put(path("/" + id + "/content")),
            "{\"source\":%s,\"contentVersion\":0,\"fleet\":[\"%s\"]}"
                .formatted(json(computed(manager, List.of(entry(hauler.getId())))), alpha.getId()))
        .andExpect(status().isOk());
    entityManager.flush();
    String before = plan(id);

    jdbc.update("DELETE FROM mission_unit WHERE id = ?", alpha.getId());
    entityManager.clear();

    list(reader)
        .andExpect(jsonPath("$.routes[0].fleetChanged").value(true))
        .andExpect(jsonPath("$.routes[0].ships[0].changes", contains("UNIT_GONE")))
        .andExpect(jsonPath("$.routes[0].ships[0].unitName").value("Alpha"));
    assertThat(plan(id)).isEqualTo(before);
  }

  @Test
  void aRecomputationForAFleetThatIsGoneIsRefusedAndLeavesThePlan() throws Exception {
    String id = added();
    MissionUnit alpha = unit("Alpha");
    fly(id, 0, alpha).andExpect(status().isOk());
    entityManager.flush();
    jdbc.update("DELETE FROM mission_unit WHERE id = ?", alpha.getId());
    entityManager.clear();
    String before = row(id);

    replace(id, 1, List.of())
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_FLEET_CHANGED"));

    entityManager.flush();
    assertThat(row(id)).isEqualTo(before);
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void aMissionThatIsOverFreezesItsRoutesUntilItIsOpenedAgain(String over) throws Exception {
    String first = added();
    String second = JsonPath.read(body(add(1)), "$.routes[1].id");
    MissionUnit alpha = unit("Alpha");
    fly(first, 0, alpha).andExpect(status().isOk());
    RouteBase before = computed(manager, List.of(entry(hauler.getId())));
    turn(over);
    jdbc.update("DELETE FROM mission_unit WHERE id = ?", alpha.getId());
    entityManager.clear();
    final String stored = row(first);

    refused(add(2));
    refused(
        perform(
            manager,
            put(path("/" + first + "/content")),
            "{\"source\":%s,\"contentVersion\":1}".formatted(json(before))));
    refused(perform(manager, post(path("/" + first + "/open")), ""));
    refused(perform(manager, post(path("/" + first + "/plan")), "{}"));
    refused(perform(manager, post(path("/search")), fleet(alpha.getId())));
    entityManager.flush();
    assertThat(row(first)).isEqualTo(stored);

    list(reader)
        .andExpect(jsonPath("$.frozen").value(true))
        .andExpect(jsonPath("$.routes[0].fleetChanged").value(false))
        .andExpect(jsonPath("$.routes[0].ships[0].unitName").value("Alpha"))
        .andExpect(jsonPath("$.routes[0].ships[0].changes", hasSize(0)));
    perform(reader, get(path("/" + first)), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plan.stops").isNotEmpty());
    ended(perform(reader, post(path("/" + first + "/copy")), ""), reader);
    perform(manager, put(path("/" + first + "/label")), label(0)).andExpect(status().isOk());
    int version = JsonPath.read(body(list(reader)), "$.routesVersion");
    perform(manager, put(path("/order")), order(version, second, first)).andExpect(status().isOk());
    perform(manager, delete(path("/" + second)).param("routesVersion", "" + (version + 1)), "")
        .andExpect(status().isOk());

    turn("PLANNED");
    list(reader)
        .andExpect(jsonPath("$.frozen").value(false))
        .andExpect(jsonPath("$.routes[0].fleetChanged").value(true));
    ended(perform(reader, post(path("/" + first + "/open")), ""), reader);
    add(version + 2).andExpect(status().isCreated());
  }

  @Test
  void aChangedFleetIsToldToTheUnitsThatLeftAndToThoseThatJoined() throws Exception {
    String id = added();
    User left = accounts.member("left");
    User joined = accounts.member("joined");
    MissionUnit alpha = unit("Alpha");
    MissionUnit bravo = unit("Bravo");
    crew(alpha, participant(left, null));
    crew(bravo, participant(joined, null));
    entityManager.flush();
    entityManager.clear();
    fly(id, 0, alpha).andExpect(status().isOk());

    fly(id, 1, bravo).andExpect(status().isOk());

    assertThat(notices(NotificationEventType.MISSION_ROUTE_PLAN_CHANGED))
        .extracting(NoticeEvent::contextRecipientUserIds)
        .containsExactly(Set.of(left.getId()), Set.of(left.getId(), joined.getId()));
  }

  @Test
  void aMissionTheCallerMayNotSeeShowsNoRoute() throws Exception {
    String id = added();
    OrgUnit theirs =
        OrgUnitFixtures.persistedSquadron(squadrons, "Own " + UUID.randomUUID(), "OWN", null);
    mission.setIsInternal(true);
    mission.setOwningOrgUnit(theirs);
    missions.saveAndFlush(mission);
    entityManager.clear();

    list(reader).andExpect(status().isForbidden());
    perform(reader, get(path("/" + id)), "").andExpect(status().isForbidden());
    perform(reader, post(path("/" + id + "/open")), "").andExpect(status().isForbidden());
    perform(reader, post(path("/" + id + "/copy")), "{\"name\":\"Mine\"}")
        .andExpect(status().isForbidden());
  }

  @Test
  void aUnitWithoutAShipCannotJoinTheFleet() throws Exception {
    MissionUnit escort = new MissionUnit();
    escort.setMission(mission);
    escort.setName("Escort");
    entityManager.persist(escort);
    entityManager.flush();

    list(reader).andExpect(jsonPath("$.units[0].obstacle").value("NO_SHIP"));
    perform(manager, post(path("/search")), fleet(escort.getId()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_FLEET_UNIT_WITHOUT_SHIP"));
  }

  @Test
  void deletingAMissionDeletesItsRoutes() throws Exception {
    added();
    entityManager.flush();
    assertThat(routesInTheTable()).isEqualTo(1);

    service.deleteMission(mission.getId());
    entityManager.flush();

    assertThat(routesInTheTable()).isZero();
  }

  @Test
  void everyWriteIsAuditedOnceWithoutTheRoutesName() throws Exception {
    String id = added();
    perform(manager, put(path("/" + id + "/label")), label(0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.labelVersion").value(1));
    perform(manager, put(path("/" + id + "/label")), label(0)).andExpect(status().isConflict());
    replace(id, 0, List.of()).andExpect(status().isOk());
    perform(manager, put(path("/order")), order(1, id)).andExpect(status().isOk());
    perform(manager, delete(path("/" + id)).param("routesVersion", "2"), "")
        .andExpect(status().isOk());

    entityManager.flush();
    List<AuditEvent> written =
        audits.findAll().stream()
            .filter(event -> mission.getId().equals(event.getSubjectId()))
            .toList();
    assertThat(written)
        .extracting(AuditEvent::getEventType)
        .containsExactlyInAnyOrder(
            MissionAuditEventType.MISSION_ROUTE_ADDED,
            MissionAuditEventType.MISSION_ROUTE_LABEL_CHANGED,
            MissionAuditEventType.MISSION_ROUTE_PLAN_UPDATED,
            MissionAuditEventType.MISSION_ROUTES_REORDERED,
            MissionAuditEventType.MISSION_ROUTE_REMOVED);
    assertThat(written)
        .extracting(AuditEvent::getDetails)
        .allSatisfy(details -> assertThat(details).doesNotContain("Ore", "Handle two", "secret"));
  }

  @Test
  void aCrewBoardChangeRecordsNoRouteEvent() throws Exception {
    added();
    User gunner = accounts.member("gunner");
    MissionUnit alpha = unit("Alpha");
    MissionParticipant participant = participant(gunner, null);
    entityManager.flush();
    entityManager.clear();

    perform(
            manager,
            post("/api/v1/missions/" + mission.getId() + "/units/" + alpha.getId() + "/crew"),
            "{\"participantId\":\"%s\",\"jobTypeIds\":[]}".formatted(participant.getId()))
        .andExpect(status().isOk());

    entityManager.flush();
    assertThat(routeEvents()).containsExactly(MissionAuditEventType.MISSION_ROUTE_ADDED);
  }

  @Test
  void theFleetNamesAnOwnerExactlyAsTheCrewBoardDoes() throws Exception {
    User owner = accounts.member("owner");
    owner.setDisplayName("Pilot");
    participate(owner);
    unit("Alpha", owner);
    entityManager.flush();
    entityManager.clear();

    for (User caller : List.of(reader, manager, owner)) {
      String board = body(perform(caller, get("/api/v1/missions/" + mission.getId()), ""));
      Map<String, Object> onTheBoard = JsonPath.read(board, "$.assignedUnits[0].ship.owner");

      list(caller).andExpect(jsonPath("$.units[0].owner").value(onTheBoard));
      assertThat(onTheBoard)
          .containsEntry("displayName", "Pilot")
          .doesNotContainValue(owner.getUsername());
    }
  }

  @Test
  void anOverviewShowsTheStoredFiguresInTheMissionsOrder() throws Exception {
    added();
    add(1);
    mission("Empty");
    entityManager.flush();

    Map<UUID, List<MissionRouteOverview>> found = overviews.ofMissions(List.of(mission.getId()));

    assertThat(found).containsOnlyKeys(mission.getId());
    assertThat(found.get(mission.getId()))
        .hasSize(2)
        .allSatisfy(route -> {
          assertThat(route.name()).isEqualTo("Ore");
          assertThat(route.title()).isNotBlank();
          assertThat(route.ships()).isEqualTo(1);
          assertThat(route.profit()).isNotNull();
        });
    settings.putSettingValue("traderoutes.enabled", "false");
    assertThat(overviews.ofMissions(List.of(mission.getId()))).isEmpty();
  }

  @Test
  void theToolSwitchedOffHidesTheRoutesAndKeepsThem() throws Exception {
    String id = added();
    settings.putSettingValue("traderoutes.enabled", "false");

    list(manager).andExpect(status().isNotFound());

    settings.putSettingValue("traderoutes.enabled", "true");
    list(manager).andExpect(status().isOk()).andExpect(jsonPath("$.routes[0].id").value(id));
  }

  private static void carriesCargo(ShipType type) {
    type.setIsQuantumCapable(true);
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal(64));
  }

  private Mission mission(String name) {
    Mission planned = new Mission();
    planned.setName(name);
    planned.setStatus("PLANNED");
    planned.setIsInternal(false);
    planned.addManager(manager);
    return missions.saveAndFlush(planned);
  }

  /** Gives the mission another status. */
  private void turn(String status) {
    mission = missions.findById(mission.getId()).orElseThrow();
    mission.setStatus(status);
    missions.saveAndFlush(mission);
    entityManager.clear();
  }

  private static void refused(ResultActions answer) throws Exception {
    answer
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_MISSION_FINISHED"));
  }

  /** Hides the mission from everybody outside a new unit. */
  private OrgUnit makeInternal() {
    OrgUnit unit =
        OrgUnitFixtures.persistedSquadron(squadrons, "Inner " + UUID.randomUUID(), "INNR", null);
    mission.setOwningOrgUnit(unit);
    mission.setIsInternal(true);
    entityManager.flush();
    return unit;
  }

  private ResultActions send(ManagingCall call, String id, UUID unit) throws Exception {
    return switch (call) {
      case ADD -> add(1);
      case ORDER -> perform(manager, put(path("/order")), order(1, id));
      case LABEL -> perform(manager, put(path("/" + id + "/label")), label(0));
      case CONTENT -> replace(id, 0, List.of());
      case REMOVE -> perform(manager, delete(path("/" + id)).param("routesVersion", "1"), "");
      case PLAN -> perform(manager, post(path("/" + id + "/plan")), "{}");
      case SEARCH -> perform(manager, post(path("/search")), fleet(unit));
    };
  }

  /** Reads the stored routes of a mission with the counter of their order. */
  private String routesOf(Mission planned) {
    return jdbc.queryForObject(
        """
        SELECT m.routes_version || ' ' || coalesce(jsonb_agg(to_jsonb(r) ORDER BY r.id)::text, '')
        FROM mission m LEFT JOIN trade_route_mission r ON r.mission_id = m.id
        WHERE m.id = ? GROUP BY m.id
        """,
        String.class,
        planned.getId());
  }

  private List<AuditEventType> routeEvents() {
    return audits.findAll().stream()
        .filter(event -> mission.getId().equals(event.getSubjectId()))
        .map(AuditEvent::getEventType)
        .filter(type -> type.name().startsWith("MISSION_ROUTE"))
        .toList();
  }

  private MissionUnit unit(String name) {
    return unit(name, null);
  }

  private MissionUnit unit(String name, @Nullable User shipOwner) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(name);
    if (shipOwner == null) {
      unit.setShipType(hauler);
    } else {
      unit.setShip(accounts.ship(shipOwner, hauler));
    }
    entityManager.persist(unit);
    entityManager.flush();
    return unit;
  }

  private String created(String path, String body, String field) throws Exception {
    return JsonPath.read(
        body(perform(manager, post(path), body).andExpect(status().isCreated())), field);
  }

  private void participate(User user) {
    participant(user, null);
    entityManager.flush();
  }

  private MissionParticipant participant(@Nullable User user, @Nullable String guestName) {
    MissionParticipant participant = new MissionParticipant();
    participant.setMission(mission);
    participant.setUser(user);
    participant.setGuestName(guestName);
    entityManager.persist(participant);
    return participant;
  }

  private void crew(MissionUnit unit, MissionParticipant participant) {
    MissionCrew member = new MissionCrew();
    member.setMissionUnit(unit);
    member.setParticipant(participant);
    entityManager.persist(member);
  }

  /** Reads what the units bring today, as a planning job would have been given it. */
  private List<RouteShipEntry> fleetEntries(MissionUnit... flown) {
    return List.of(flown).stream()
        .map(_ -> new RouteShipEntry(hauler.getId(), null, null, null, 0, null, null, HOLD))
        .toList();
  }

  private static RouteShipEntry entry(UUID shipType) {
    return new RouteShipEntry(shipType, null, null, null, 0, null, null, null);
  }

  /** Computes a route of the manager whose one ship, own or of a type, starts with a set amount. */
  private RouteBase withStartingCapital(@Nullable UUID hangarShip, @Nullable UUID shipType) {
    return JobsForSaving.ended(
        jobs,
        new JobOwner(manager.getId(), RouteJobChannel.WEB),
        made.route(),
        JobsForSaving.REQUEST.withShips(
            List.of(
                new RouteShipEntry(
                    shipType, null, hangarShip, null, 0, STARTING_CAPITAL, null, null))),
        List.of(new RouteJobShip(hauler.getId(), hangarShip, 64, HOLD, null)));
  }

  private RouteBase computed(User member, List<RouteShipEntry> ships) {
    JobOwner owner = new JobOwner(member.getId(), RouteJobChannel.WEB);
    return ships.isEmpty()
        ? JobsForSaving.ended(jobs, owner, made.route())
        : JobsForSaving.ended(
            jobs,
            owner,
            made.route(),
            JobsForSaving.REQUEST.withShips(ships),
            ships.stream()
                .map(ship -> new RouteJobShip(hauler.getId(), null, 64, HOLD, null))
                .toList());
  }

  private String added() throws Exception {
    return JsonPath.read(body(add(0).andExpect(status().isCreated())), "$.routes[0].id");
  }

  private ResultActions add(long version) throws Exception {
    return perform(manager, post(path("")), creation(version));
  }

  private String creation(long version) {
    return "{\"source\":%s,\"name\":\"Ore\",\"routesVersion\":%d}"
        .formatted(json(computed(manager, List.of())), version);
  }

  private ResultActions replace(String id, long version, List<RouteShipEntry> ships)
      throws Exception {
    return perform(
        manager,
        put(path("/" + id + "/content")),
        "{\"source\":%s,\"contentVersion\":%d}".formatted(json(computed(manager, ships)), version));
  }

  private ResultActions fly(String id, long version, MissionUnit unit) throws Exception {
    return perform(
        manager,
        put(path("/" + id + "/content")),
        "{\"source\":%s,\"contentVersion\":%d,\"fleet\":[\"%s\"]}"
            .formatted(
                json(computed(manager, List.of(entry(hauler.getId())))), version, unit.getId()));
  }

  private static String label(long version) {
    return "{\"name\":\"Handle two\",\"note\":\"secret\",\"labelVersion\":" + version + "}";
  }

  private static String order(long version, String... ids) {
    return "{\"routeIds\":[\"%s\"],\"routesVersion\":%d}"
        .formatted(String.join("\",\"", ids), version);
  }

  private static String fleet(UUID unit) {
    return "{\"fleet\":[{\"unitId\":\"%s\",\"reservedScu\":0}]}".formatted(unit);
  }

  private static String json(RouteBase source) {
    return "{\"jobId\":\"%s\",\"routeIndex\":%d}".formatted(source.jobId(), source.routeIndex());
  }

  private String path(String rest) {
    return "/api/v1/missions/" + mission.getId() + "/trade-routes" + rest;
  }

  private String plan(String id) {
    return jdbc.queryForObject(
        "SELECT route::text FROM trade_route_mission WHERE id = ?",
        String.class,
        UUID.fromString(id));
  }

  private String row(String id) {
    return jdbc.queryForObject(
        "SELECT to_jsonb(r)::text FROM trade_route_mission r WHERE id = ?",
        String.class,
        UUID.fromString(id));
  }

  private void ended(ResultActions started, User member) throws Exception {
    UUID job =
        UUID.fromString(JsonPath.read(body(started.andExpect(status().isAccepted())), "$.id"));
    JobOwner owner = new JobOwner(member.getId(), RouteJobChannel.WEB);
    await().pollInSameThread().until(() -> jobs.read(job, owner).status().isEnded());
    entityManager.flush();
  }

  private Integer routesInTheTable() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM trade_route_mission WHERE mission_id = ?",
        Integer.class,
        mission.getId());
  }

  private List<NoticeEvent> notices(NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private ResultActions list(User caller) throws Exception {
    return perform(caller, get(path("")), "");
  }

  private ResultActions perform(User caller, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    if (pinned != null) {
      request.header(RequestScopeResolver.ACTIVE_ORG_UNIT_HEADER, pinned);
    }
    return mockMvc.perform(
        request
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.getId().toString()))
                    .authorities(new SimpleGrantedAuthority(Roles.authority(role))))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String body(ResultActions answer) throws Exception {
    return answer.andReturn().getResponse().getContentAsString();
  }

  /** The calls only a manager of the mission may make. */
  private enum ManagingCall {
    ADD,
    ORDER,
    LABEL,
    CONTENT,
    REMOVE,
    PLAN,
    SEARCH
  }
}
