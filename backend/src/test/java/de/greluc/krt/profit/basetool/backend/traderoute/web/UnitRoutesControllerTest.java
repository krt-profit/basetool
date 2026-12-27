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
import static org.hamcrest.Matchers.nullValue;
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
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Bereich;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteUserErasure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The route lists of the org units (REQ-TRADE-093 to REQ-TRADE-096, REQ-TRADE-166). */
@SpringBootTest
@Transactional
class UnitRoutesControllerTest {

  private static final String PATH = "/api/v1/trade-routes/unit";
  private static final String FLIGHT = "/api/v1/trade-routes/flight";
  private static final String PIN = "X-Active-Org-Unit-Id";
  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final RouteShipValues CRAFTED =
      new RouteShipValues(72, List.of(1, 8), false, null);

  @Autowired private WebApplicationContext context;
  @Autowired private SystemSettings settings;
  @Autowired private RouteJobs jobs;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitRepository orgUnits;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private AuditEventRepository audits;
  @Autowired private TradeRouteUserErasure erasure;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private final RandomRoutes made = new RandomRoutes();
  private MockMvc mockMvc;
  private HangarFixtures accounts;
  private OrgUnit area;
  private OrgUnit unit;
  private OrgUnit sibling;
  private User contributor;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    settings.putSettingValue("traderoutes.enabled", "true");
    String tag = UUID.randomUUID().toString().substring(0, 8);
    accounts = HangarFixtures.of(context).withTag("Unit" + tag);
    Bereich above = new Bereich();
    above.setName("Area " + tag);
    above.setShorthand("A" + tag);
    area = orgUnits.saveAndFlush(above);
    unit = OrgUnitFixtures.persistedSquadron(squadrons, "One " + tag, "1" + tag, area);
    sibling = OrgUnitFixtures.persistedSquadron(squadrons, "Two " + tag, "2" + tag, area);
    contributor = memberOf("contributor", unit);
  }

  @Test
  void aSavedRouteWithAHangarShipBecomesItsTypeWithoutTheStartingCapital() throws Exception {
    String saved =
        body(
            perform(
                    as(contributor),
                    post("/api/v1/trade-routes/saved"),
                    "{\"name\":\"Mine\",\"source\":" + json(computedWithHangarShip()) + "}")
                .andExpect(status().isCreated()));

    String id =
        id(
            perform(
                    as(contributor),
                    post(PATH),
                    "{\"owningOrgUnitId\":\"%s\",\"savedRouteId\":\"%s\",\"name\":\" Ore \"}"
                        .formatted(unit.getId(), JsonPath.<String>read(saved, "$.id")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ore"))
                .andExpect(jsonPath("$.unit.id").value(unit.getId().toString()))
                .andExpect(jsonPath("$.contributorName").value(contributor.getEffectiveName()))
                .andExpect(jsonPath("$.own").value(true))
                .andExpect(jsonPath("$.manageable").value(true)));

    entityManager.flush();
    String stored =
        jdbc.queryForObject(
            "SELECT request::text || ships::text || route::text FROM trade_route_unit WHERE id = ?",
            String.class,
            UUID.fromString(id));
    assertThat(stored)
        .contains(SHIP_TYPE.toString())
        .doesNotContain(HANGAR_SHIP.toString(), "917352");
    assertThat(
            jdbc.queryForObject(
                "SELECT request #>> '{ships,0,values,scu}' FROM trade_route_unit" + " WHERE id = ?",
                Integer.class,
                UUID.fromString(id)))
        .isEqualTo(72);
  }

  @Test
  void theToolSwitchedOffHidesTheRoutesAndKeepsThem() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    settings.putSettingValue("traderoutes.enabled", "false");

    perform(as(contributor), get(PATH), "")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTES_DISABLED"));

    settings.putSettingValue("traderoutes.enabled", "true");
    perform(as(contributor), get(PATH), "").andExpect(jsonPath("$[*].id").value(contains(id)));
  }

  @Test
  void theHundredAndFirstRouteOfAUnitIsRefusedAndAnotherUnitsNot() throws Exception {
    memberships.saveAndFlush(membership(contributor, sibling, MembershipRole.MEMBER));
    String first = id(add(contributor, unit).andExpect(status().isCreated()));
    jdbc.update(
        "INSERT INTO trade_route_unit (id, owning_org_unit_id, name, snapshot_at, request, ships,"
            + " route, data_version, title, stop_count, ship_count, profit)"
            + " SELECT gen_random_uuid(), owning_org_unit_id, name, snapshot_at, request, ships,"
            + " route, data_version, title, stop_count, ship_count, profit"
            + " FROM trade_route_unit CROSS JOIN generate_series(2, ?) WHERE id = ?",
        UnitRouteService.MAX_PER_UNIT,
        UUID.fromString(first));

    add(contributor, unit)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_UNIT_LIMIT_REACHED"));
    add(contributor, sibling).andExpect(status().isCreated());
    perform(as(contributor), get(PATH + "/targets"), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].routes").value(contains(100, 1)))
        .andExpect(jsonPath("$[0].limit").value(100));
  }

  @Test
  void aShownRouteMarksNoEstimateWhoseReasonItsShipsConceal() throws Exception {
    RouteBase source = computed(contributor, made.routeWithoutReasons());
    String id = id(add(contributor, unit, source).andExpect(status().isCreated()));
    entityManager.flush();
    jdbc.update(
        "UPDATE trade_route_unit SET route = jsonb_set(route, '{estimated}', 'true') WHERE id = ?",
        UUID.fromString(id));
    entityManager.clear();

    perform(as(contributor), get(PATH + "/" + id), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plan.estimated").value(false));
  }

  @Test
  void aRouteIsSeenInItsUnitAndByTheLeadershipAboveItOnly() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    RequestPostProcessor stranger = as(memberOf("stranger", sibling));
    RequestPostProcessor leader = as(seated("leader", area, MembershipRole.BEREICHSLEITER));

    perform(as(memberOf("mate", unit)), get(PATH), "")
        .andExpect(jsonPath("$[*].id").value(contains(id)))
        .andExpect(jsonPath("$[0].own").value(false))
        .andExpect(jsonPath("$[0].manageable").value(false));
    perform(leader, get(PATH), "")
        .andExpect(jsonPath("$[*].id").value(contains(id)))
        .andExpect(jsonPath("$[0].manageable").value(true));
    perform(leader, post(PATH + "/" + id + "/open"), "").andExpect(status().isAccepted());
    perform(leader, get(PATH + "/" + id), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.id").value(id))
        .andExpect(jsonPath("$.summary.manageable").value(true))
        .andExpect(jsonPath("$.summary.snapshotAt").isNotEmpty())
        .andExpect(jsonPath("$.plan.stops.length()").value(10));

    for (Object unreadable : new Object[] {id, UUID.randomUUID()}) {
      perform(stranger, get(PATH + "/" + unreadable), "")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.detail").value("Unit route not found"));
    }
    perform(stranger, get(PATH), "").andExpect(jsonPath("$").isEmpty());
    perform(stranger, get(PATH + "?orgUnitId=" + unit.getId()), "")
        .andExpect(status().isForbidden());
    perform(stranger, post(PATH + "/" + id + "/open"), "").andExpect(status().isNotFound());
    perform(stranger, put(PATH + "/" + id + "/label"), label(0)).andExpect(status().isNotFound());
    perform(stranger, delete(PATH + "/" + id + "?contentVersion=0"), "")
        .andExpect(status().isNotFound());
  }

  @Test
  void onlyWhoReadsEveryUnitIsToldSo() throws Exception {
    add(contributor, unit).andExpect(status().isCreated());
    SimpleGrantedAuthority admin = new SimpleGrantedAuthority(Roles.authority(Roles.ADMIN));

    perform(as(contributor), get(PATH + "/reach"), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.everyUnit").value(false));
    perform(as(contributor, admin), get(PATH + "/reach"), "")
        .andExpect(jsonPath("$.everyUnit").value(true));
    perform(as(contributor, admin), get(PATH + "/reach").header(PIN, unit.getId()), "")
        .andExpect(jsonPath("$.everyUnit").value(false));
  }

  @Test
  void thePinnedUnitNarrowsTheListAndTheTargets() throws Exception {
    memberships.saveAndFlush(membership(contributor, sibling, MembershipRole.MEMBER));
    add(contributor, unit).andExpect(status().isCreated());
    String theirs = id(add(contributor, sibling).andExpect(status().isCreated()));

    perform(as(contributor), get(PATH).header(PIN, sibling.getId()), "")
        .andExpect(jsonPath("$[*].id").value(contains(theirs)));
    perform(as(contributor), get(PATH + "/targets").header(PIN, sibling.getId()), "")
        .andExpect(jsonPath("$[*].unit.id").value(contains(sibling.getId().toString())));
  }

  @Test
  void aMemberAddsOnlyToTheirOwnUnitsAndAMissionManagerToTheirs() throws Exception {
    add(contributor, sibling).andExpect(status().isForbidden());
    User manager = accounts.member("manager");

    perform(
            as(manager, new OrgUnitContextualAuthority(Roles.MISSION_MANAGER, sibling.getId())),
            post(PATH),
            creation(sibling, computed(manager)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.manageable").value(true));
  }

  @Test
  void aMateMayNotChangeAnEntryAndAnOfficerAndAMissionManagerMay() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    User mate = memberOf("mate", unit);
    User officer = seated("officer", area, MembershipRole.BEREICHSLEITER);

    perform(as(mate), put(PATH + "/" + id + "/label"), label(0)).andExpect(status().isForbidden());
    perform(as(mate), put(PATH + "/" + id + "/content"), content(mate, 0))
        .andExpect(status().isForbidden());
    perform(as(mate), delete(PATH + "/" + id + "?contentVersion=0"), "")
        .andExpect(status().isForbidden());

    perform(as(officer), put(PATH + "/" + id + "/label"), label(0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.labelVersion").value(1))
        .andExpect(jsonPath("$.contributorName").value(contributor.getEffectiveName()));
    perform(
            as(mate, new OrgUnitContextualAuthority(Roles.MISSION_MANAGER, unit.getId())),
            put(PATH + "/" + id + "/content"),
            content(mate, 0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.contentVersion").value(1));
  }

  @Test
  void aContributorWhoLeftTheUnitMayNoLongerChangeTheirEntry() throws Exception {
    memberships.saveAndFlush(membership(contributor, sibling, MembershipRole.MEMBER));
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    entityManager.flush();
    jdbc.update(
        "DELETE FROM org_unit_membership WHERE user_id = ? AND org_unit_id = ?",
        contributor.getId(),
        unit.getId());
    entityManager.clear();

    perform(as(contributor), put(PATH + "/" + id + "/label"), label(0))
        .andExpect(status().isNotFound());
    perform(
            as(seated("officer", area, MembershipRole.BEREICHSLEITER)),
            delete(PATH + "/" + id + "?contentVersion=0"),
            "")
        .andExpect(status().isNoContent());
  }

  @Test
  void aStaleCounterIsRefusedAndNoRequestMovesARoute() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    perform(as(contributor), put(PATH + "/" + id + "/label"), label(0)).andExpect(status().isOk());

    perform(as(contributor), put(PATH + "/" + id + "/label"), label(0))
        .andExpect(status().isConflict());
    perform(as(contributor), put(PATH + "/" + id + "/content"), content(contributor, 7))
        .andExpect(status().isConflict());
    perform(as(contributor), delete(PATH + "/" + id + "?contentVersion=7"), "")
        .andExpect(status().isConflict());
    perform(
            as(contributor),
            put(PATH + "/" + id + "/label"),
            "{\"name\":\"n\",\"labelVersion\":1,\"owningOrgUnitId\":\"" + sibling.getId() + "\"}")
        .andExpect(status().isOk());
    entityManager.flush();
    assertThat(
            jdbc.queryForObject(
                "SELECT owning_org_unit_id FROM trade_route_unit WHERE id = ?",
                UUID.class,
                UUID.fromString(id)))
        .isEqualTo(unit.getId());
    perform(
            as(contributor),
            post(PATH),
            "{\"owningOrgUnitId\":\"" + unit.getId() + "\",\"name\":\"no source\"}")
        .andExpect(status().isBadRequest());
  }

  @Test
  void aFlightNamesTheUnitRouteItCameFromWhileItsPilotReadsIt() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    User mate = memberOf("mate", unit);
    fly(memberOf("stranger", sibling), id).andExpect(status().isNotFound());
    perform(as(mate), post(FLIGHT), started(computed(mate), "")).andExpect(status().isBadRequest());

    fly(mate, id)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.sourceKind").value("UNIT"))
        .andExpect(jsonPath("$.unitRouteId").value(id))
        .andExpect(jsonPath("$.savedRouteId").value(nullValue()))
        .andExpect(jsonPath("$.sourceName").value("Handle"));
    perform(as(contributor), put(PATH + "/" + id + "/label"), label(0)).andExpect(status().isOk());
    perform(as(mate), get(FLIGHT), "").andExpect(jsonPath("$.sourceName").value("Handle two"));
    entityManager.flush();
    assertThat(storedFlight(mate)).doesNotContain("Handle");
    jdbc.update(
        "UPDATE trade_route_unit SET owning_org_unit_id = ? WHERE id = ?",
        sibling.getId(),
        UUID.fromString(id));
    entityManager.clear();
    perform(as(mate), get(FLIGHT), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.unitRouteId").value(id))
        .andExpect(jsonPath("$.sourceName").value(nullValue()));
    jdbc.update("DELETE FROM trade_route_unit WHERE id = ?", UUID.fromString(id));
    entityManager.clear();
    perform(as(mate), get(FLIGHT), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sourceName").value(nullValue()));
  }

  @Test
  void aFlownRouteReplacesTheUnitRouteUnderItsRights() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    User mate = memberOf("mate", unit);
    String content = PATH + "/" + id + "/content";
    String theirs = flown(fly(mate, id), 0);
    String mine = flown(fly(contributor, id), 0);
    String before = row(id);

    perform(as(mate), put(content), theirs).andExpect(status().isForbidden());
    perform(as(contributor), put(content), theirs).andExpect(status().isNotFound());
    perform(as(contributor), put(content), mine.replace("\"routeCounter\":0", "\"routeCounter\":9"))
        .andExpect(status().isConflict());
    entityManager.flush();
    assertThat(row(id)).isEqualTo(before);

    perform(as(contributor), put(content), mine)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.contentVersion").value(1));
    perform(as(contributor), get(FLIGHT), "").andExpect(status().isOk());
    perform(
            as(mate),
            post(PATH),
            theirs.replace(
                "\"contentVersion\":0",
                "\"name\":\"Flown\",\"owningOrgUnitId\":\"" + unit.getId() + "\""))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("Flown"));
  }

  @Test
  void openingAUnitRouteChangesNeitherItsContentNorItsCounters() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    entityManager.flush();
    String before = row(id);
    User reader = memberOf("reader", unit);

    String opened =
        body(
            perform(as(reader), post(PATH + "/" + id + "/open"), "")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.job.kind").value("REPLAN")));

    UUID job = UUID.fromString(JsonPath.read(opened, "$.job.id"));
    JobOwner owner = new JobOwner(reader.getId(), RouteJobChannel.WEB);
    await().pollInSameThread().until(() -> jobs.read(job, owner).status().isEnded());
    entityManager.flush();
    assertThat(row(id)).isEqualTo(before);
  }

  @Test
  void deletingTheContributorsAccountKeepsTheRouteWithoutAContributor() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    entityManager.flush();
    erasure.erase(contributor.getId(), UUID.randomUUID());
    entityManager.flush();
    jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", contributor.getId());
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", contributor.getId());
    jdbc.update("DELETE FROM app_user WHERE id = ?", contributor.getId());
    entityManager.clear();

    perform(as(memberOf("mate", unit)), get(PATH), "")
        .andExpect(jsonPath("$[*].id").value(contains(id)))
        .andExpect(jsonPath("$[0].contributorName").value(nullValue()));
    assertThat(audits.findAll())
        .filteredOn(event -> contributor.getId().equals(event.getTargetUserId()))
        .extracting(AuditEvent::getDetails)
        .contains("savedRoutes=0 shares=0 unitRoutesUncredited=1");
  }

  @Test
  void everyWriteIsAuditedOnceWithItsUnitAndNeverWithItsName() throws Exception {
    String id = id(add(contributor, unit).andExpect(status().isCreated()));
    perform(as(contributor), put(PATH + "/" + id + "/label"), label(0)).andExpect(status().isOk());
    perform(as(contributor), put(PATH + "/" + id + "/content"), content(contributor, 0))
        .andExpect(status().isOk());
    perform(as(contributor), delete(PATH + "/" + id + "?contentVersion=1"), "")
        .andExpect(status().isNoContent());

    entityManager.flush();
    List<AuditEvent> events =
        audits.findAll().stream()
            .filter(event -> UUID.fromString(id).equals(event.getSubjectId()))
            .toList();
    assertThat(events)
        .extracting(event -> String.valueOf(event.getEventType()))
        .containsExactlyInAnyOrder(
            "UNIT_ROUTE_CREATED",
            "UNIT_ROUTE_LABEL_CHANGED",
            "UNIT_ROUTE_CONTENT_REPLACED",
            "UNIT_ROUTE_DELETED");
    assertThat(events)
        .allSatisfy(event -> {
          assertThat(event.getSubjectLabel()).startsWith("Terminal ");
          assertThat(event.getDetails())
              .contains("orgUnit=SQUADRON:" + unit.getId(), "stops=9", "ships=1", "version=");
          assertThat(event.getSubjectLabel() + event.getDetails())
              .doesNotContain("Handle", "secret");
        });
  }

  private ResultActions add(User member, OrgUnit owner) throws Exception {
    return add(member, owner, computed(member));
  }

  private ResultActions add(User member, OrgUnit owner, RouteBase source) throws Exception {
    return perform(as(member), post(PATH), creation(owner, source));
  }

  private static String creation(OrgUnit owner, RouteBase source) {
    return "{\"owningOrgUnitId\":\"%s\",\"name\":\"Handle\",\"note\":\"secret\",\"source\":%s}"
        .formatted(owner.getId(), json(source));
  }

  private String content(User member, long version) {
    return "{\"source\":%s,\"contentVersion\":%d}".formatted(json(computed(member)), version);
  }

  private ResultActions fly(User member, String routeId) throws Exception {
    return perform(
        as(member),
        post(FLIGHT),
        started(computed(member), ",\"unitRouteId\":\"" + routeId + "\""));
  }

  private static String started(RouteBase source, String more) {
    return "{\"startId\":\"%s\",\"jobId\":\"%s\",\"routeIndex\":%d,\"sourceKind\":\"UNIT\"%s}"
        .formatted(UUID.randomUUID(), source.jobId(), source.routeIndex(), more);
  }

  private static String flown(ResultActions started, long version) throws Exception {
    return "{\"source\":{\"flightId\":\"%s\",\"routeCounter\":0},\"contentVersion\":%d}"
        .formatted(id(started.andExpect(status().isCreated())), version);
  }

  private static String label(long version) {
    return "{\"name\":\"Handle two\",\"note\":\"secret\",\"labelVersion\":" + version + "}";
  }

  private RouteBase computed(User member) {
    return computed(member, made.route());
  }

  private RouteBase computed(User member, TradeRoute found) {
    return JobsForSaving.ended(jobs, new JobOwner(member.getId(), RouteJobChannel.WEB), found);
  }

  private RouteBase computedWithHangarShip() {
    return JobsForSaving.ended(
        jobs,
        new JobOwner(contributor.getId(), RouteJobChannel.WEB),
        made.route(),
        JobsForSaving.REQUEST.withShips(
            List.of(new RouteShipEntry(null, null, HANGAR_SHIP, null, 0, 917_352L, null, null))),
        List.of(new RouteJobShip(SHIP_TYPE, HANGAR_SHIP, 64, CRAFTED, null)));
  }

  private static String json(RouteBase source) {
    return "{\"jobId\":\"%s\",\"routeIndex\":%d}".formatted(source.jobId(), source.routeIndex());
  }

  private String storedFlight(User pilot) {
    return jdbc.queryForObject(
        "SELECT f::text FROM trade_route_flight f WHERE user_id = ?", String.class, pilot.getId());
  }

  private String row(String id) {
    return jdbc.queryForObject(
        "SELECT r::text FROM trade_route_unit r WHERE id = ?", String.class, UUID.fromString(id));
  }

  private User memberOf(String name, OrgUnit orgUnit) {
    return seated(name, orgUnit, MembershipRole.MEMBER);
  }

  private User seated(String name, OrgUnit orgUnit, MembershipRole role) {
    User user = accounts.member(name);
    memberships.saveAndFlush(membership(user, orgUnit, role));
    return user;
  }

  private OrgUnitMembership membership(User user, OrgUnit orgUnit, MembershipRole role) {
    OrgUnitMembership membership =
        OrgUnitFixtures.persistedMembership(memberships, user, orgUnit.getId());
    membership.setRole(role);
    return membership;
  }

  private static RequestPostProcessor as(User user, GrantedAuthority... grants) {
    List<GrantedAuthority> authorities = new ArrayList<>(List.of(grants));
    authorities.add(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)));
    return jwt().jwt(token -> token.subject(user.getId().toString())).authorities(authorities);
  }

  private ResultActions perform(
      RequestPostProcessor caller, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request.with(caller).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private static String body(ResultActions answer) throws Exception {
    return answer.andReturn().getResponse().getContentAsString();
  }

  private static String id(ResultActions answer) throws Exception {
    return JsonPath.read(body(answer), "$.id");
  }
}
