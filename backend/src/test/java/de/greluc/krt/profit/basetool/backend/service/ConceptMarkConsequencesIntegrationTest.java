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

package de.greluc.krt.profit.basetool.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * What an administrator's concept mark does to the hangar ships and mission units of a ship type,
 * end to end against Postgres (REQ-P4K-081, REQ-HANGAR-006, REQ-HANGAR-030): the type's ships are
 * set to {@code PLEDGE} and lose their fitted mark, each one recorded, the units of unfinished
 * missions let go of them with the gap notice, finished missions keep them, and each member whose
 * hangar holds the type is told once.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events rather than
 * as delivered rows.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class ConceptMarkConsequencesIntegrationTest {

  private static final String PATH = "/api/v1/ship-types/{id}/concept-override";

  private static final String TAG = "ConceptMark" + UUID.randomUUID().toString().substring(0, 8);

  private static final String JAVELIN = TAG + " Javelin";

  @Autowired private WebApplicationContext context;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionUnitRepository missionUnitRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private ShipType javelin;
  private ShipType cutlass;
  private User admin;
  private User ada;
  private User bob;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    admin = user("concept-admin");
    ada = user("concept-ada");
    bob = user("concept-bob");
    javelin = shipType(JAVELIN);
    cutlass = shipType(TAG + " Cutlass");
  }

  @Test
  void aConceptMarkSetsTheTypesShipsToPledge_clearsTheirFittedMarks_andRecordsEachShip()
      throws Exception {
    Ship inGame = ship(ada, javelin, ShipOrigin.IN_GAME, true);
    Ship unknown = ship(ada, javelin, ShipOrigin.UNKNOWN, false);
    Ship pledgedFitted = ship(bob, javelin, ShipOrigin.PLEDGE, true);
    Ship pledged = ship(bob, javelin, ShipOrigin.PLEDGE, false);
    Ship otherType = ship(ada, cutlass, ShipOrigin.IN_GAME, true);
    long inGameVersion = version(inGame);

    mark("CONCEPT_SHIP", 0);

    assertThat(origin(inGame)).isEqualTo(ShipOrigin.PLEDGE);
    assertThat(fitted(inGame)).isFalse();
    assertThat(originLocked(inGame)).as("the origin stays editable once flight ready").isFalse();
    assertThat(version(inGame)).isEqualTo(inGameVersion + 1);
    assertThat(origin(unknown)).isEqualTo(ShipOrigin.PLEDGE);
    assertThat(fitted(pledgedFitted)).isFalse();
    assertThat(origin(otherType)).isEqualTo(ShipOrigin.IN_GAME);
    assertThat(fitted(otherType)).isTrue();

    assertThat(shipUpdates(inGame))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("details").toString())
              .isEqualTo("changed=origin,fitted cause=CONCEPT_MARK");
          assertThat(row.get("target_user_id")).isEqualTo(ada.getId());
          assertThat(row.get("actor_user_id")).isEqualTo(admin.getId());
          assertThat(row.get("subject_label")).isEqualTo(JAVELIN);
        });
    assertThat(shipUpdates(unknown))
        .extracting(row -> row.get("details").toString())
        .containsExactly("changed=origin cause=CONCEPT_MARK");
    assertThat(shipUpdates(pledgedFitted))
        .extracting(row -> row.get("details").toString())
        .containsExactly("changed=fitted cause=CONCEPT_MARK");
    assertThat(shipUpdates(pledged)).as("a ship the mark leaves alone").isEmpty();
    assertThat(shipUpdates(otherType)).isEmpty();
    assertThat(markEvents())
        .singleElement()
        .satisfies(details ->
            assertThat(details)
                .contains("cause=OVERRIDE", "from=FLIGHT_READY", "to=CONCEPT_SHIP")
                .contains("shipsSetToPledge=2", "fittedCleared=2"));
  }

  @Test
  void aConceptMarkReleasesTheTypesShipsFromUnfinishedMissions_whileFinishedOnesKeepThem()
      throws Exception {
    Ship planned = ship(ada, javelin, ShipOrigin.IN_GAME, false);
    Ship active = ship(ada, javelin, ShipOrigin.PLEDGE, false);
    Ship history = ship(bob, javelin, ShipOrigin.PLEDGE, false);
    Mission open = mission("PLANNED");
    Mission running = mission("ACTIVE");
    Mission done = mission("COMPLETED");
    Mission cancelled = mission("CANCELLED");
    UUID alpha = unit(open, "Alpha", planned, bob);
    UUID bravo = unit(running, "Bravo", active, null);
    UUID charlie = unit(done, "Charlie", history, bob);
    UUID delta = unit(cancelled, "Delta", history, null);
    entityManager.flush();

    mark("CONCEPT_SHIP", 0);

    for (UUID released : List.of(alpha, bravo)) {
      assertThat(shipOf(released)).as("unit %s lets go of the ship", released).isNull();
      assertThat(typeOf(released))
          .as("unit %s keeps its type", released)
          .isEqualTo(javelin.getId());
    }
    assertThat(shipOf(charlie)).as("a completed mission keeps its ship").isEqualTo(history.getId());
    assertThat(shipOf(delta)).as("a cancelled mission keeps its ship").isEqualTo(history.getId());

    List<NoticeEvent> gaps = notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION);
    assertThat(gaps)
        .hasSize(2)
        .allSatisfy(notice -> {
          assertThat(notice.renderParams())
              .containsEntry("causeCode", "NOT_FLIGHT_READY")
              .containsEntry("shipType", JAVELIN);
          assertThat(notice.actorSub()).isEqualTo(admin.getId());
        });
    assertThat(gaps)
        .extracting(NoticeEvent::contextMissionId)
        .containsExactlyInAnyOrder(open.getId(), running.getId());
    assertThat(gaps)
        .filteredOn(notice -> open.getId().equals(notice.contextMissionId()))
        .extracting(NoticeEvent::contextRecipientUserId)
        .containsExactly(bob.getId());
    assertThat(unitAudit(done)).isEmpty();
    assertThat(unitAudit(cancelled)).isEmpty();
    assertThat(unitAudit(open))
        .containsExactly("unit=" + alpha + " shipDetached=" + planned.getId());
  }

  @Test
  void aConceptMarkTellsEachMemberWhoseHangarHoldsTheTypeOnce() throws Exception {
    ship(ada, javelin, ShipOrigin.IN_GAME, true);
    ship(ada, javelin, ShipOrigin.PLEDGE, false);
    ship(bob, javelin, ShipOrigin.UNKNOWN, false);
    User carol = user("concept-carol");
    ship(carol, cutlass, ShipOrigin.IN_GAME, true);

    mark("CONCEPT_SHIP", 0);

    List<NoticeEvent> told = notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE);
    assertThat(told)
        .extracting(NoticeEvent::contextRecipientUserId)
        .containsExactlyInAnyOrder(ada.getId(), bob.getId());
    assertThat(told)
        .allSatisfy(notice -> {
          assertThat(notice.actorSub()).isEqualTo(admin.getId());
          assertThat(notice.renderParams())
              .containsEntry("markCode", "CONCEPT_SHIP")
              .containsEntry("conceptShips", JAVELIN)
              .containsEntry("flightReady", "");
        });
  }

  @Test
  void aTypeThatBecomesFlightReadyLosesOnlyItsMark_andItsHoldersAreTold() throws Exception {
    Ship held = ship(ada, javelin, ShipOrigin.IN_GAME, true);
    Mission open = mission("PLANNED");
    mark("CONCEPT_SHIP", 0);
    UUID later = unit(open, "Echo", null, null);
    entityManager.flush();
    long version = version(held);
    events.clear();

    mark("AUTOMATIC", 1);

    assertThat(origin(held))
        .as("the origin stays as the mark left it")
        .isEqualTo(ShipOrigin.PLEDGE);
    assertThat(fitted(held)).isFalse();
    assertThat(version(held)).isEqualTo(version);
    assertThat(shipUpdates(held)).hasSize(1);
    assertThat(shipOf(later)).isNull();
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION)).isEmpty();
    assertThat(notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE))
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("markCode", "FLIGHT_READY")
              .containsEntry("flightReady", JAVELIN)
              .containsEntry("conceptShips", "");
        });
    assertThat(markEvents())
        .anySatisfy(details ->
            assertThat(details)
                .contains("from=CONCEPT_SHIP", "to=FLIGHT_READY")
                .contains("shipsSetToPledge=0", "fittedCleared=0"));
  }

  /**
   * Sets the override of the test's Javelin as the test's admin.
   *
   * @param state the override wanted
   * @param version the override counter sent
   * @throws Exception when the request fails
   */
  private void mark(@NotNull String state, long version) throws Exception {
    mockMvc
        .perform(
            put(PATH, javelin.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"" + state + "\",\"version\":" + version + "}")
                .with(asAdmin()))
        .andExpect(status().isOk());
    entityManager.flush();
    entityManager.clear();
  }

  /**
   * The test's admin as the caller.
   *
   * @return the request post-processor
   */
  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  /**
   * Saves a member.
   *
   * @param name the username prefix
   * @return the saved member
   */
  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(name + "-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  /**
   * Saves a ship type the game files list.
   *
   * @param name its name
   * @return the saved type
   */
  private ShipType shipType(@NotNull String name) {
    ShipType type = new ShipType();
    type.setName(name);
    type.setP4kUuid(UUID.randomUUID());
    return shipTypeRepository.saveAndFlush(type);
  }

  /**
   * Saves a ship of a member.
   *
   * @param owner the member who owns it
   * @param type the ship's type
   * @param origin the stored origin
   * @param fitted whether it is marked fitted
   * @return the saved ship
   */
  private Ship ship(
      @NotNull User owner, @NotNull ShipType type, @NotNull ShipOrigin origin, boolean fitted) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(origin);
    ship.setFitted(fitted);
    return shipRepository.saveAndFlush(ship);
  }

  /**
   * Saves a mission in a status.
   *
   * @param status the mission's status code
   * @return the saved mission
   */
  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  /**
   * Saves a mission unit of the Javelin type.
   *
   * @param mission the unit's mission
   * @param name the unit's name
   * @param ship the assigned ship, or {@code null}
   * @param responsible the unit's responsible member, or {@code null}
   * @return the unit's id
   */
  private UUID unit(
      @NotNull Mission mission,
      @NotNull String name,
      @Nullable Ship ship,
      @Nullable User responsible) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(name);
    unit.setShipType(entityManager.getReference(ShipType.class, javelin.getId()));
    unit.setShip(ship == null ? null : entityManager.getReference(Ship.class, ship.getId()));
    unit.setResponsibleUser(responsible);
    return missionUnitRepository.save(unit).getId();
  }

  private ShipOrigin origin(@NotNull Ship ship) {
    return ShipOrigin.valueOf(column(ship, "origin", String.class));
  }

  private boolean fitted(@NotNull Ship ship) {
    return Boolean.TRUE.equals(column(ship, "fitted", Boolean.class));
  }

  private boolean originLocked(@NotNull Ship ship) {
    return Boolean.TRUE.equals(column(ship, "origin_locked", Boolean.class));
  }

  private long version(@NotNull Ship ship) {
    return column(ship, "version", Long.class);
  }

  private <T> T column(@NotNull Ship ship, @NotNull String column, @NotNull Class<T> type) {
    entityManager.flush();
    return jdbc.queryForObject("SELECT " + column + " FROM ship WHERE id = ?", type, ship.getId());
  }

  private UUID shipOf(@NotNull UUID unit) {
    return jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  private UUID typeOf(@NotNull UUID unit) {
    return jdbc.queryForObject(
        "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  /**
   * Reads the {@code HANGAR_SHIP_UPDATED} rows recorded for a ship.
   *
   * @param ship the ship whose audit rows are read
   * @return the rows with their details, target, actor and label
   */
  private List<Map<String, Object>> shipUpdates(@NotNull Ship ship) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details, target_user_id, actor_user_id, subject_label FROM audit_event"
            + " WHERE event_type = 'HANGAR_SHIP_UPDATED' AND subject_id = ?",
        ship.getId());
  }

  /**
   * Reads the details of the Javelin's concept-mark events.
   *
   * @return the details, oldest first
   */
  private List<String> markEvents() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event"
            + " WHERE event_type = 'CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED' AND subject_id = ?"
            + " ORDER BY occurred_at",
        String.class,
        javelin.getId());
  }

  private List<String> unitAudit(@NotNull Mission mission) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'MISSION_UNIT_UPDATED'"
            + " AND subject_id = ?",
        String.class,
        mission.getId());
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }
}
