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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRelocation;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRelocationMoved;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommandRepository;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * The loaners in „Meine Schiffe" and the admin member hangar through the REST API (REQ-HANGAR-042):
 * the order, the kind filter and the relation to the granting ships, the loaner edit by the member
 * and by an admin with its audit and notice, the unit change, the readiness, the officer's fitted
 * reset, the home location for all, the patch relocation and the loaners each concept type grants.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class HangarLoanerEntriesIntegrationTest {

  private static final String TAG = "Entries" + UUID.randomUUID().toString().substring(0, 8);

  /** Two rows of concept ships and one of a game ship. */
  private static final String[][] FIRST = {
    {"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}, {"Mustang", "Arrow"}
  };

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private ShipRelocation shipRelocation;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private OrgUnitMembershipRepository membershipRepository;
  @Autowired private SpecialCommandRepository specialCommandRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private final JsonMapper json = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType hullC;
  private ShipType arrow;
  private User ada;
  private User bob;
  private User admin;
  private SpecialCommand adasCommand;
  private SpecialCommand foreignCommand;
  private Ship ownHullC;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    kraken = shipType("Kraken", false);
    hullD = shipType("Hull D", false);
    hullE = shipType("Hull E", false);
    mustang = shipType("Mustang", true);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    hullC = shipType("Hull C", true);
    arrow = shipType("Arrow", true);
    ada = member("ada");
    bob = member("bob");
    admin = member("admin");
    adasCommand = command("Ada SK", "ASK");
    foreignCommand = command("Foreign SK", "FSK");
    membership(ada, adasCommand.getId());
    membership(bob, foreignCommand.getId());
    ship(ada, hullD, "Hull D of Ada");
    ship(ada, hullE, "Hull E of Ada");
    ship(ada, kraken, "Kraken of Ada");
    ownHullC = ship(ada, hullC, "Own Hull C");
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    matrix.keep(FIRST);
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull D, E", hullD, hullE);
    matrix.mapShip("Mustang", mustang);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Hull C", hullC);
    matrix.mapLoaner("Arrow", arrow);
    events.clear();
  }

  @Test
  void aLoanerFollowsTheOwnShipsOfItsType_namingItsGrantingTypes_andAGrantingShipNamesItsLoaners()
      throws Exception {
    myShips("")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(7))
        .andExpect(jsonPath("$.content[0].id").value(ownHullC.getId().toString()))
        .andExpect(jsonPath("$.content[0].loanerLinks").doesNotExist())
        .andExpect(jsonPath("$.content[1].id").value(loanerId(hullC).toString()))
        .andExpect(jsonPath("$.content[1].origin.value").value("LOANER"))
        .andExpect(jsonPath("$.content[1].loaner").value(true))
        .andExpect(jsonPath("$.content[0].loaner").value(false))
        .andExpect(jsonPath("$.content[1].insurance").doesNotExist())
        .andExpect(
            jsonPath("$.content[1].loanerLinks.grantedBy[*].name")
                .value(contains(hullD.getName(), hullE.getName())))
        .andExpect(
            jsonPath("$.content[2].loanerLinks.grants[*].name").value(contains(hullC.getName())))
        .andExpect(
            jsonPath("$.content[4].loanerLinks.grants[*].name")
                .value(contains(mole.getName(), polaris.getName())))
        .andExpect(
            jsonPath("$.content[6].loanerLinks.grantedBy[*].name")
                .value(contains(kraken.getName())));
  }

  @Test
  void
      theKindFilterNarrowsTheListAndItsCount_theSearchFindsALoanerByItsType_andTheOriginLeavesItOut()
          throws Exception {
    myShips("&kind=LOANER").andExpect(jsonPath("$.totalElements").value(3));
    myShips("&kind=SHIP").andExpect(jsonPath("$.totalElements").value(4));
    myShips("&search=Polaris")
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].id").value(loanerId(polaris).toString()));
    myShips("&origin=PLEDGE").andExpect(jsonPath("$.totalElements").value(4));
    myShips("&fitted=false").andExpect(jsonPath("$.totalElements").value(4));
  }

  @Test
  void theMemberEditsALoanersLocationAndFittedMark_auditedAsALoaner_andAStaleVersionConflicts()
      throws Exception {
    UUID loaner = loanerId(polaris);
    Location location = location(false);

    editLoaner(as(ada), "/api/v1/hangar/loaners/" + loaner, location.getId(), true, 0L)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fitted").value(true))
        .andExpect(jsonPath("$.location.id").value(location.getId().toString()));

    assertThat(details("HANGAR_SHIP_UPDATED", loaner))
        .containsExactly("changed=fitted,location loaner=true");
    editLoaner(as(ada), "/api/v1/hangar/loaners/" + loaner, null, false, 0L)
        .andExpect(status().isConflict());
    assertThat(events.stream(NoticeEvent.class)).as("the member's own edit tells nobody").isEmpty();
  }

  @Test
  void anotherMembersLoanerIsForbidden_aShipIsNoLoaner_andTheVersionIsRequired() throws Exception {
    UUID loaner = loanerId(polaris);

    editLoaner(as(bob), "/api/v1/hangar/loaners/" + loaner, null, true, 0L)
        .andExpect(status().isForbidden());
    editLoaner(as(ada), "/api/v1/hangar/loaners/" + ownHullC.getId(), null, true, 0L)
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            put("/api/v1/hangar/loaners/" + loaner)
                .with(as(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fitted\":true}"))
        .andExpect(status().isBadRequest());
    assertThat(fitted(loaner)).isFalse();
  }

  @Test
  void anAdminsEditTellsTheMemberInTheLoanerWording() throws Exception {
    UUID loaner = loanerId(mole);

    editLoaner(
            asAdmin(),
            "/api/v1/hangar/admin/users/" + ada.getId() + "/loaners/" + loaner,
            null,
            true,
            0L)
        .andExpect(status().isOk());

    assertThat(notices(NotificationEventType.HANGAR_CHANGED_BY_ADMIN))
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("kindCode", "LOANER")
              .containsEntry("changeCode", "UPDATED")
              .containsEntry("shipType", mole.getName());
        });
    entityManager.flush();
    editLoaner(
            asAdmin(),
            "/api/v1/hangar/admin/users/" + bob.getId() + "/loaners/" + loaner,
            null,
            false,
            1L)
        .andExpect(status().isForbidden());
  }

  @Test
  void aLoanerChangesItsOwnUnit_singleAndInBulk_auditedAsALoaner() throws Exception {
    UUID loaner = loanerId(polaris);

    changeUnit(loaner, adasCommand.getId()).andExpect(status().isOk());
    assertThat(details("HANGAR_SHIP_ORG_UNIT_CHANGED", loaner))
        .singleElement()
        .asString()
        .endsWith(" loaner=true");
    changeUnit(loanerId(mole), foreignCommand.getId()).andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/api/v1/hangar/ships/bulk-org-unit")
                .with(as(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsString(
                        Map.of(
                            "shipIds",
                            List.of(loanerId(mole), ownHullC.getId()),
                            "orgUnitId",
                            adasCommand.getId()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(2));
    entityManager.flush();
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type ="
                    + " 'HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED' AND target_user_id = ?",
                String.class,
                ada.getId()))
        .startsWith("changed=2 skipped=0 ")
        .endsWith(" loaners=1");
  }

  @Test
  void theReadinessCountsALoanerAsAShip_andTheOfficersResetClearsItAndCountsIt() throws Exception {
    mockMvc
        .perform(get("/api/v1/hangar/my-ships/readiness").with(as(ada)))
        .andExpect(jsonPath("$.total").value(4))
        .andExpect(jsonPath("$.fitted").value(0));
    UUID loaner = loanerId(polaris);
    jdbc.update("UPDATE ship SET fitted = TRUE WHERE id IN (?, ?)", loaner, ownHullC.getId());
    entityManager.clear();
    mockMvc
        .perform(get("/api/v1/hangar/my-ships/readiness").with(as(ada)))
        .andExpect(jsonPath("$.total").value(4))
        .andExpect(jsonPath("$.fitted").value(2));

    mockMvc
        .perform(post("/api/v1/hangar/ships/reset-fitted").with(asAdmin()))
        .andExpect(status().isOk());

    assertThat(fitted(loaner)).isFalse();
    assertThat(notices(NotificationEventType.HANGAR_FITTED_RESET_FOR_OWNER))
        .filteredOn(notice -> ada.getId().equals(notice.contextRecipientUserId()))
        .singleElement()
        .satisfies(notice -> assertThat(notice.renderParams()).containsEntry("count", "2"));
  }

  @Test
  void theHomeLocationForAllSetsTheLoanersLocation() throws Exception {
    Location home = location(true);

    mockMvc
        .perform(
            post("/api/v1/hangar/ships/home-location")
                .with(as(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("locationId", home.getId()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.updatedCount").value(7));

    assertThat(locationOf(loanerId(polaris))).isEqualTo(home.getId());
  }

  @Test
  void thePatchRelocationMovesTheLoanersWithTheShips_andCountsThemApart() {
    Location target = location(true);
    entityManager.flush();

    ShipRelocationMoved moved =
        shipRelocation.relocate(ada.getId(), Instant.now().plusSeconds(60), target.getId());

    assertThat(moved).isEqualTo(new ShipRelocationMoved(4, 3));
    assertThat(locationOf(loanerId(mole))).isEqualTo(target.getId());
  }

  @Test
  void theLinesReadTheGrantingTypesTheLoanerKeeps_andAHiddenLoanerIsNotNamedOnItsGrantingShip()
      throws Exception {
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?, ?)",
        ada.getId(),
        mole.getId(),
        Timestamp.from(Instant.now()));
    jdbc.update(
        "UPDATE ship SET loaner_granting_types = CAST(? AS uuid[]) WHERE id = ?",
        UuidArrayLiteral.of(List.of(hullD.getId())),
        loanerId(polaris));

    myShips("&visibility=ALL")
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(entry(ownShipId(kraken)) + ".loanerLinks.grants[*].name").value(empty()))
        .andExpect(
            jsonPath(entry(ownShipId(hullD)) + ".loanerLinks.grants[*].name")
                .value(containsInAnyOrder(hullC.getName(), polaris.getName())))
        .andExpect(
            jsonPath(entry(loanerId(polaris)) + ".loanerLinks.grantedBy[*].name")
                .value(contains(hullD.getName())))
        .andExpect(
            jsonPath(entry(loanerId(mole)) + ".loanerLinks.grantedBy[*].name")
                .value(contains(kraken.getName())));
  }

  @Test
  void theAdminMemberHangarFiltersByKind_withTheCountsOfMeineSchiffe() throws Exception {
    adminShips("&kind=LOANER")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.content[*].loaner").value(everyItem(is(true))));
    adminShips("&kind=SHIP")
        .andExpect(jsonPath("$.totalElements").value(4))
        .andExpect(jsonPath("$.content[*].loaner").value(everyItem(is(false))));
    adminShips("").andExpect(jsonPath("$.totalElements").value(7));
  }

  @Test
  void theLoanerGrantsNameTheLoanersOfEachConceptType() throws Exception {
    mockMvc
        .perform(get("/api/v1/hangar/loaner-grants").with(as(ada)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.shipTypeId == '" + kraken.getId() + "')].loaners[*].name")
                .value(contains(mole.getName(), polaris.getName())))
        .andExpect(
            jsonPath("$[?(@.shipTypeId == '" + hullE.getId() + "')].loaners[*].name")
                .value(contains(hullC.getName())))
        .andExpect(jsonPath("$[*].shipTypeId").value(not(hasItem(mustang.getId().toString()))));
  }

  private ResultActions myShips(@NotNull String query) throws Exception {
    return mockMvc.perform(get("/api/v1/hangar/my-ships?size=50" + query).with(as(ada)));
  }

  private ResultActions adminShips(@NotNull String query) throws Exception {
    return mockMvc.perform(
        get("/api/v1/hangar/admin/users/" + ada.getId() + "/ships?size=50" + query)
            .with(asAdmin()));
  }

  /**
   * Selects one entry of a hangar page by its id.
   *
   * @param id the entry's id
   * @return the JSON path of the entry
   */
  private static String entry(@NotNull UUID id) {
    return "$.content[?(@.id == '" + id + "')]";
  }

  private UUID ownShipId(@NotNull ShipType type) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin <> 'LOANER'",
            UUID.class,
            ada.getId(),
            type.getId()));
  }

  private ResultActions editLoaner(
      @NotNull RequestPostProcessor caller,
      @NotNull String path,
      @Nullable UUID locationId,
      boolean fitted,
      long version)
      throws Exception {
    String body =
        "{\"locationId\":"
            + (locationId == null ? "null" : "\"" + locationId + "\"")
            + ",\"fitted\":"
            + fitted
            + ",\"version\":"
            + version
            + "}";
    return mockMvc.perform(
        put(path).with(caller).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private ResultActions changeUnit(@NotNull UUID shipId, @NotNull UUID orgUnitId) throws Exception {
    return mockMvc.perform(
        put("/api/v1/hangar/ships/" + shipId + "/org-unit")
            .with(as(ada))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                json.writeValueAsString(
                    Map.of("orgUnitId", orgUnitId, "owningOrgUnitVersion", 0L))));
  }

  private UUID loanerId(@NotNull ShipType type) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin = 'LOANER'",
            UUID.class,
            ada.getId(),
            type.getId()));
  }

  private boolean fitted(@NotNull UUID shipId) {
    entityManager.flush();
    return Boolean.TRUE.equals(
        jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, shipId));
  }

  private @Nullable UUID locationOf(@NotNull UUID shipId) {
    entityManager.flush();
    return jdbc.queryForObject("SELECT location_id FROM ship WHERE id = ?", UUID.class, shipId);
  }

  private List<String> details(@NotNull String eventType, @NotNull UUID subject) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = ? AND subject_id = ?"
            + " ORDER BY occurred_at",
        String.class,
        eventType,
        subject);
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private static RequestPostProcessor as(@NotNull User caller) {
    return jwt()
        .jwt(builder -> builder.subject(caller.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("HANGAR_READ"),
            new SimpleGrantedAuthority("HANGAR_WRITE"));
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private User member(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-" + name);
    user.addRole(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow());
    return userRepository.saveAndFlush(user);
  }

  private SpecialCommand command(@NotNull String name, @NotNull String shorthand) {
    SpecialCommand command = new SpecialCommand();
    command.setName(TAG + " " + name);
    command.setShorthand(shorthand);
    return specialCommandRepository.saveAndFlush(command);
  }

  private void membership(@NotNull User user, @NotNull UUID orgUnitId) {
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(user.getId(), orgUnitId));
    membership.setUser(user);
    membership.setJoinedAt(Instant.now());
    membershipRepository.saveAndFlush(membership);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type, @NotNull String name) {
    Ship ship = new Ship();
    ship.setName(name);
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }

  private Location location(boolean home) {
    City city = new City();
    city.setName(TAG + " City " + UUID.randomUUID());
    Location location = new Location();
    location.setName(TAG + " Place " + UUID.randomUUID());
    location.setCity(cityRepository.saveAndFlush(city));
    location.setHomeLocation(home);
    return locationRepository.saveAndFlush(location);
  }
}
