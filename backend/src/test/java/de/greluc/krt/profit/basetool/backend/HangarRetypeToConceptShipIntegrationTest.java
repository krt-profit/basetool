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

package de.greluc.krt.profit.basetool.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * A hangar write that retypes an assigned ship to a concept type releases it from the units of
 * unfinished missions with the gap notice, end to end against Postgres (REQ-HANGAR-006,
 * REQ-P4K-080): each unit keeps its type and name, finished missions keep the ship, and the writer
 * is the notice's actor, whom the delivery leaves out.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events rather than
 * as delivered rows.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class HangarRetypeToConceptShipIntegrationTest {

  private static final String TAG = "ConceptRetype" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private WebApplicationContext context;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionUnitRepository missionUnitRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private final JsonMapper objectMapper = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private ShipType cutlass;
  private ShipType gladius;
  private ShipType javelin;
  private User ada;
  private User bob;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    ada = user("retype-ada");
    bob = user("retype-bob");
    cutlass = shipType(TAG + " Cutlass", false);
    gladius = shipType(TAG + " Gladius", false);
    javelin = shipType(TAG + " Javelin", true);
  }

  @Test
  void aShipRetypedToAConceptTypeLeavesItsPlannedAndActiveUnits_whileFinishedMissionsKeepIt()
      throws Exception {
    Ship ship = ship(ada, cutlass);
    Mission open = mission("PLANNED");
    Mission running = mission("ACTIVE");
    Mission done = mission("COMPLETED");
    Mission cancelled = mission("CANCELLED");
    UUID alpha = unit(open, "Alpha", ship, bob);
    UUID bravo = unit(running, "Bravo", ship, ada);
    UUID charlie = unit(done, "Charlie", ship, bob);
    UUID delta = unit(cancelled, "Delta", ship, null);
    entityManager.flush();

    retype(put("/api/v1/hangar/ships/{id}", ship.getId()), ship, javelin, owner(ada));

    for (UUID released : List.of(alpha, bravo)) {
      assertThat(shipOf(released)).as("unit %s lets go of the ship", released).isNull();
      assertThat(typeOf(released))
          .as("unit %s keeps its type", released)
          .isEqualTo(cutlass.getId());
    }
    assertThat(nameOf(alpha)).isEqualTo("Alpha");
    assertThat(shipOf(charlie)).as("a completed mission keeps the ship").isEqualTo(ship.getId());
    assertThat(shipOf(delta)).as("a cancelled mission keeps the ship").isEqualTo(ship.getId());

    List<NoticeEvent> gaps = notices();
    assertThat(gaps)
        .hasSize(2)
        .allSatisfy(notice -> {
          assertThat(notice.renderParams())
              .containsEntry("causeCode", "NOT_FLIGHT_READY")
              .containsEntry("shipType", javelin.getName());
          assertThat(notice.actorSub()).as("the writer is excluded").isEqualTo(ada.getId());
        });
    assertThat(gaps)
        .extracting(NoticeEvent::contextMissionId)
        .containsExactlyInAnyOrder(open.getId(), running.getId());
    assertThat(unitAudit(open)).containsExactly("unit=" + alpha + " shipDetached=" + ship.getId());
    assertThat(unitAudit(done)).isEmpty();
  }

  @Test
  void anAdminRetypingAMembersShipToAConceptTypeReleasesItsUnitsAsTheActor() throws Exception {
    User admin = user("retype-admin");
    Ship ship = ship(ada, cutlass);
    UUID alpha = unit(mission("PLANNED"), "Alpha", ship, ada);
    entityManager.flush();

    retype(
        put("/api/v1/hangar/admin/users/{userId}/ships/{shipId}", ada.getId(), ship.getId()),
        ship,
        javelin,
        jwt()
            .jwt(builder -> builder.subject(admin.getId().toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")));

    assertThat(shipOf(alpha)).isNull();
    assertThat(notices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.actorSub()).isEqualTo(admin.getId());
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
        });
  }

  @Test
  void aShipRetypedToAFlightReadyTypeStaysInItsUnits() throws Exception {
    Ship ship = ship(ada, cutlass);
    UUID alpha = unit(mission("PLANNED"), "Alpha", ship, bob);
    entityManager.flush();

    retype(put("/api/v1/hangar/ships/{id}", ship.getId()), ship, gladius, owner(ada));

    assertThat(shipOf(alpha)).isEqualTo(ship.getId());
    assertThat(notices()).isEmpty();
  }

  /**
   * Sends a hangar edit that changes only the ship's type.
   *
   * @param request the edit route
   * @param ship the ship as saved
   * @param type the type to set
   * @param caller the member or administrator the edit runs as
   * @throws Exception when the request fails
   */
  private void retype(
      @NotNull MockHttpServletRequestBuilder request,
      @NotNull Ship ship,
      @NotNull ShipType type,
      @NotNull RequestPostProcessor caller)
      throws Exception {
    mockMvc
        .perform(
            request
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new ShipRequestDto(
                            ship.getName(),
                            type.getId(),
                            ship.getInsurance(),
                            null,
                            false,
                            ship.getVersion(),
                            null,
                            null))))
        .andExpect(status().isOk());
    entityManager.flush();
  }

  /**
   * The member as the caller of their own hangar.
   *
   * @param member the member whose token the request carries
   * @return the request post-processor
   */
  private static RequestPostProcessor owner(@NotNull User member) {
    return jwt()
        .jwt(builder -> builder.subject(member.getId().toString()))
        .authorities(new SimpleGrantedAuthority("HANGAR_WRITE"));
  }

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
   * @param concept whether the override marks it a concept ship
   * @return the saved type
   */
  private ShipType shipType(@NotNull String name, boolean concept) {
    ShipType type = new ShipType();
    type.setName(name);
    type.setP4kUuid(UUID.randomUUID());
    ShipType saved = shipTypeRepository.saveAndFlush(type);
    if (!concept) {
      return saved;
    }
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        saved.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    return shipTypeRepository.findById(saved.getId()).orElseThrow();
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Retype probe " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }

  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  /**
   * Saves a mission unit of the Cutlass type carrying a ship.
   *
   * @param mission the unit's mission
   * @param name the unit's name
   * @param ship the assigned ship
   * @param responsible the unit's responsible member, or {@code null}
   * @return the unit's id
   */
  private UUID unit(
      @NotNull Mission mission,
      @NotNull String name,
      @NotNull Ship ship,
      @Nullable User responsible) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(name);
    unit.setShipType(entityManager.getReference(ShipType.class, cutlass.getId()));
    unit.setShip(entityManager.getReference(Ship.class, ship.getId()));
    unit.setResponsibleUser(responsible);
    return missionUnitRepository.save(unit).getId();
  }

  private UUID shipOf(@NotNull UUID unit) {
    return jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  private UUID typeOf(@NotNull UUID unit) {
    return jdbc.queryForObject(
        "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  private String nameOf(@NotNull UUID unit) {
    return jdbc.queryForObject("SELECT name FROM mission_unit WHERE id = ?", String.class, unit);
  }

  private List<String> unitAudit(@NotNull Mission mission) {
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'MISSION_UNIT_UPDATED'"
            + " AND subject_id = ?",
        String.class,
        mission.getId());
  }

  private List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(event -> event.eventType() == NotificationEventType.HANGAR_SHIP_LEFT_MISSION)
        .toList();
  }
}
