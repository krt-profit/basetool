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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.RecipeFixtures.quality;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Covers who reads the loadouts of a mission's ships and what the circle's room hears
 * (REQ-LOADOUT-033, REQ-LOADOUT-048, REQ-MISSION-039).
 */
@SpringBootTest
@Transactional
class MissionLoadoutReadsTest {

  private static final String LINES = "/api/v1/loadouts/missions/{mission}";
  private static final String ACCESS = LINES + "/access";
  private static final String LOADOUT = LINES + "/units/{unit}";
  private static final String NAME = "Geheime Eskorte";
  private static final String NOTE = "Geheimer Merksatz";
  private static final Pattern PER_REQUEST =
      Pattern.compile("\"(correlationId|instance|timestamp)\":\"[^\"]+\"");

  @Autowired private WebApplicationContext context;
  @Autowired private SquadronRepository squadrons;
  @Autowired private MissionRepository missions;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutCommandService commands;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private ActiveLoadoutService marks;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private MockMvc mockMvc;
  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User manager;
  private User owner;
  private User comrade;
  private User outsider;
  private Ship ship;
  private UUID missionId;
  private UUID alpha;
  private UUID bravo;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    hangar =
        HangarFixtures.of(context).withTag("Circle" + UUID.randomUUID().toString().substring(0, 8));
    parts = new EquipmentFixtures(context, hangar);
    new RecipeFixtures(context).recipe(parts.otherShield, 1, null);
    manager = hangar.user("manager");
    owner = hangar.user("owner");
    comrade = hangar.user("comrade");
    outsider = hangar.user("outsider");
    ship = hangar.ship(owner, parts.type);
    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadrons.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName("Aurora");
    mission.setStatus("PLANNED");
    mission.setOwner(manager);
    mission.addAssignedUnit(unit("Alpha", ship));
    mission.addAssignedUnit(unit("Bravo", ship));
    mission.addAssignedUnit(unit("Charlie", hangar.ship(outsider, parts.type)));
    mission.addParticipant(participant(owner));
    mission.addParticipant(participant(comrade));
    missionId = missions.saveAndFlush(mission).getId();
    alpha = unitNamed("Alpha");
    bravo = unitNamed("Bravo");
    renew();
  }

  @Test
  void aParticipantAndTheManager_readLinesAndLoadout_withoutWhatIsPrivate() throws Exception {
    fly(ship, 900);

    for (User reader : List.of(comrade, manager)) {
      as(reader, get(ACCESS, missionId)).andExpect(status().isNoContent());
      ResultActions lines =
          as(reader, get(LINES, missionId))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.length()").value(3))
              .andExpect(jsonPath("$[0].unitName").value("Alpha"))
              .andExpect(jsonPath("$[0].own").doesNotExist())
              .andExpect(jsonPath("$[0].line.shipId").value(ship.getId().toString()))
              .andExpect(jsonPath("$[0].line.standard").value(false));
      ResultActions loadout =
          as(reader, get(LOADOUT, missionId, alpha))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.qualities[0].quality").value(900));
      for (ResultActions answer : List.of(lines, loadout)) {
        assertThat(answer.andReturn().getResponse().getContentAsString())
            .doesNotContain(NAME, NOTE, "CRAFTED", "erkul")
            .doesNotContainIgnoringCase("acquisition")
            .doesNotContainIgnoringCase("note");
      }
    }
  }

  @Test
  void everyoneOutsideTheCircle_isAnsweredAsForAnUnknownMission() throws Exception {
    for (String path : List.of(ACCESS, LINES)) {
      assertThat(refusal(outsider, get(path, missionId)))
          .isEqualTo(refusal(outsider, get(path, UUID.randomUUID())));
    }
    assertThat(refusal(outsider, get(LOADOUT, missionId, alpha)))
        .isEqualTo(refusal(outsider, get(LOADOUT, UUID.randomUUID(), alpha)));
  }

  @Test
  void anInternalMissionOfAUnitTheOwnerLeft_isAnsweredAsAnUnknownOne() throws Exception {
    fly(ship, 900);
    jdbc.update("UPDATE mission SET is_internal = true WHERE id = ?", missionId);
    jdbc.update(
        "INSERT INTO mission_managers (mission_id, user_id) VALUES (?, ?)",
        missionId,
        outsider.getId());
    renew();

    for (User reader : List.of(manager, outsider, comrade)) {
      as(reader, get("/api/v1/missions/{mission}", missionId)).andExpect(status().isForbidden());
      for (String path : List.of(ACCESS, LINES)) {
        assertThat(refusal(reader, get(path, missionId)))
            .isEqualTo(refusal(reader, get(path, UUID.randomUUID())));
      }
      assertThat(refusal(reader, get(LOADOUT, missionId, alpha)))
          .isEqualTo(refusal(reader, get(LOADOUT, UUID.randomUUID(), alpha)));
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void theEndOfTheMission_closesTheCircle_forParticipantsAndManagers(String finished)
      throws Exception {
    jdbc.update("UPDATE mission SET status = ? WHERE id = ?", finished, missionId);
    renew();

    for (User reader : List.of(comrade, manager)) {
      for (String path : List.of(ACCESS, LINES)) {
        assertThat(refusal(reader, get(path, missionId)))
            .isEqualTo(refusal(reader, get(path, UUID.randomUUID())));
      }
    }
  }

  @Test
  void aParticipantWhoLeftTheRoster_readsNothing_andAnOwnerWhoLeftShowsNothing() throws Exception {
    choose(
        alpha,
        loadouts
            .create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Chosen", null))
            .id());
    jdbc.update(
        "DELETE FROM mission_participant WHERE mission_id = ? AND user_id = ?",
        missionId,
        owner.getId());
    renew();

    assertThat(refusal(owner, get(ACCESS, missionId)))
        .isEqualTo(refusal(owner, get(ACCESS, UUID.randomUUID())));
    as(comrade, get(LINES, missionId))
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[?(@.line != null)]").isEmpty());
    as(comrade, get(LOADOUT, missionId, alpha)).andExpect(status().isNotFound());
  }

  @Test
  void oneShipInTwoUnits_showsEachUnitsOwnChoice() throws Exception {
    fly(ship, 900);
    UUID bare =
        loadouts.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Bare", null)).id();
    choose(alpha, bare);

    as(comrade, get(LOADOUT, missionId, alpha))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.qualities.length()").value(0));
    as(comrade, get(LOADOUT, missionId, bravo))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.qualities.length()").value(1));
    as(comrade, get(LINES, missionId))
        .andExpect(
            jsonPath("$[?(@.line != null)].unitId")
                .value(containsInAnyOrder(alpha.toString(), bravo.toString())));
  }

  @Test
  void onlyTheOwner_isToldTheChoiceAndTheNames() throws Exception {
    fly(ship, 900);
    UUID other =
        loadouts.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Other", null)).id();
    choose(alpha, other);

    as(owner, get(LINES, missionId))
        .andExpect(jsonPath("$[0].own.loadoutId").value(other.toString()))
        .andExpect(jsonPath("$[0].own.choiceVersion").value(1))
        .andExpect(jsonPath("$[0].own.loadouts[*].name").value(contains(NAME, "Other")))
        .andExpect(jsonPath("$[0].own.loadouts[*].active").value(contains(true, false)))
        .andExpect(jsonPath("$[1].own.loadoutId").value(nullValue()))
        .andExpect(jsonPath("$[1].own.choiceVersion").value(0))
        .andExpect(jsonPath("$[2].own").doesNotExist());
    as(manager, get(LINES, missionId)).andExpect(jsonPath("$[?(@.own != null)]").isEmpty());
  }

  @Test
  void aShipWhoseTypeCarriesNoLoadouts_offersItsOwnerNoChoice() throws Exception {
    ShipType none = hangar.shipType("Bare", false);
    MissionUnit delta = unit("Delta", hangar.ship(owner, none));
    delta.setShipType(none);
    missions.findById(missionId).orElseThrow().addAssignedUnit(delta);
    renew();

    as(owner, get(LINES, missionId))
        .andExpect(jsonPath("$[0].own").exists())
        .andExpect(jsonPath("$[3].unitName").value("Delta"))
        .andExpect(jsonPath("$[3].line").doesNotExist())
        .andExpect(jsonPath("$[3].own").doesNotExist());
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheShips() throws Exception {
    fly(ship, 900);
    long few = queries(3);
    for (String name : List.of("Delta", "Echo", "Foxtrot")) {
      Ship more = hangar.ship(owner, parts.type);
      fly(more, 900);
      missions.findById(missionId).orElseThrow().addAssignedUnit(unit(name, more));
    }

    assertThat(queries(6)).isEqualTo(few);
  }

  private long queries(int ships) throws Exception {
    renew();
    return StatementCounter.preparedBy(
        () -> as(owner, get(LINES, missionId)).andExpect(jsonPath("$.length()").value(ships)));
  }

  @Test
  void theCirclesRoom_hearsLoadoutsAndChoices_butNoNote_andTheMissionsRoomHearsNoChoice()
      throws Exception {
    fly(ship, 900);
    UUID other =
        loadouts.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Other", null)).id();
    clearInvocations(publisher);

    notes.create(owner.getId(), other, new LoadoutNoteCreateRequest(SHIELD, NOTE));
    verify(publisher, never())
        .publishAfterCommit(
            argThat(topic -> topic.topicClass() == LiveSyncTopicClass.MISSION_LOADOUTS), any());

    choose(alpha, other);
    verify(publisher).publishAfterCommit(eq(room()), eq(List.of("loadouts")));
    verify(publisher, never())
        .publishAfterCommit(
            argThat(topic -> topic.topicClass() == LiveSyncTopicClass.MISSION), any());
    clearInvocations(publisher);

    commands.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Third", null));
    verify(publisher).publishAfterCommit(eq(room()), eq(List.of("loadouts")));
  }

  private LiveSyncTopic room() {
    return LiveSyncTopic.of(LiveSyncTopicClass.MISSION_LOADOUTS, missionId);
  }

  private void choose(UUID unit, UUID loadout) throws Exception {
    as(
            owner,
            put("/api/v1/missions/{mission}/units/{unit}/loadout", missionId, unit)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loadoutId\":\"%s\",\"choiceVersion\":0}".formatted(loadout)))
        .andExpect(status().isOk());
    renew();
  }

  private String refusal(User reader, MockHttpServletRequestBuilder request) throws Exception {
    String body =
        as(reader, request)
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return PER_REQUEST.matcher(body).replaceAll("");
  }

  private ResultActions as(User reader, MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc.perform(
        request.with(
            jwt()
                .jwt(token -> token.subject(reader.getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))));
  }

  private UUID unitNamed(String name) {
    return jdbc.queryForObject(
        "SELECT id FROM mission_unit WHERE mission_id = ? AND name = ?",
        UUID.class,
        missionId,
        name);
  }

  private MissionUnit unit(String name, Ship carried) {
    MissionUnit unit = new MissionUnit();
    unit.setName(name);
    unit.setShip(carried);
    unit.setShipType(parts.type);
    return unit;
  }

  private static MissionParticipant participant(User user) {
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(user);
    return participant;
  }

  private void renew() {
    entityManager.flush();
    entityManager.clear();
  }

  private void fly(@NotNull Ship flown, int quality) {
    UUID loadout =
        loadouts.create(owner.getId(), flown.getId(), new LoadoutCreateRequest(NAME, null)).id();
    equipment.save(
        owner.getId(),
        loadout,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(
                    SHIELD,
                    parts.otherShield,
                    Acquisition.CRAFTED,
                    null,
                    List.of(quality(0, quality)))),
            null,
            List.of()));
    notes.create(owner.getId(), loadout, new LoadoutNoteCreateRequest(SHIELD, NOTE));
    marks.change(owner.getId(), flown.getId(), new ActiveLoadoutRequest(loadout, 0L));
  }
}
