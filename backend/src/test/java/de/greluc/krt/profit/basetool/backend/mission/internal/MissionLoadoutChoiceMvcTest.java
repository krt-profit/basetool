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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionLoadoutReader;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionShipLoadout;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** Covers who chooses the loadout of a ship for a mission and what ends the choice. */
@SpringBootTest
@Transactional
class MissionLoadoutChoiceMvcTest {

  private static final String MEMBER = "ROLE_KRT_MEMBER";
  private static final String ADMIN = "ROLE_ADMIN";
  private static final String UNIT = "/api/v1/missions/{mission}/units/{unit}";
  private static final String CHOICE = UNIT + "/loadout";
  private static final Pattern PER_REQUEST =
      Pattern.compile("\"(correlationId|instance|timestamp)\":\"[^\"]+\"");

  @Autowired private WebApplicationContext context;
  @Autowired private MissionRepository missions;
  @Autowired private MissionParticipantService participants;
  @Autowired private SquadronRepository squadrons;
  @Autowired private MissionLoadoutReader reader;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private User owner;
  private User manager;
  private User wingman;
  private Ship ship;
  private Ship otherShip;
  private UUID escort;
  private UUID racing;
  private UUID missionId;
  private UUID unitId;
  private UUID ownerRow;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Choice" + UUID.randomUUID());
    ShipType type = hangar.shipType("Gladius", true);
    jdbc.update(
        "INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, types, flags,"
            + " port_tags, required_tags)"
            + " VALUES (?, ?, 0, 'hardpoint_shield', '{Shield}', '{}', '{}', '{}')",
        UUID.randomUUID(),
        type.getId());
    owner = hangar.user("owner");
    manager = hangar.user("manager");
    wingman = hangar.user("wingman");
    ship = hangar.ship(owner, type);
    otherShip = hangar.ship(owner, type);
    escort = loadout(ship, "Escort");
    racing = loadout(ship, "Racing");

    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadrons.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName("Aurora");
    mission.setStatus("PLANNED");
    mission.setOwner(manager);
    MissionUnit unit = new MissionUnit();
    unit.setName("Alpha");
    unit.setShip(ship);
    unit.setShipType(type);
    mission.addAssignedUnit(unit);
    Mission stored = missions.saveAndFlush(mission);
    missionId = stored.getId();
    unitId = stored.getAssignedUnits().iterator().next().getId();
    join(wingman);
    ownerRow = join(owner);
  }

  @Test
  void theOwnerChooses_andTheAuditRowNamesNoLoadout() throws Exception {
    read(owner).andExpect(status().isOk()).andExpect(jsonPath("$.choiceVersion").value(0));
    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());

    choose(escort, 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shipId").value(ship.getId().toString()))
        .andExpect(jsonPath("$.loadoutId").value(escort.toString()))
        .andExpect(jsonPath("$.choiceVersion").value(1));
    choose(escort, 1).andExpect(jsonPath("$.choiceVersion").value(1));

    assertThat(flown()).isEqualTo(new LoadoutChoice.Stored(escort));
    assertThat(audits("MISSION_UNIT_LOADOUT_CHOSEN"))
        .singleElement()
        .asString()
        .isEqualTo("unit=" + unitId + " state=SET");

    choose(null, 1).andExpect(jsonPath("$.loadoutId").doesNotExist());
    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
    assertThat(audits("MISSION_UNIT_LOADOUT_CHOSEN")).hasSize(2);
  }

  @Test
  void aStaleCounter_isAConflict_andKeepsTheChoice() throws Exception {
    choose(escort, 0).andExpect(status().isOk());

    choose(racing, 0)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));

    assertThat(flown()).isEqualTo(new LoadoutChoice.Stored(escort));
  }

  @Test
  void aManagerAndAnAdmin_areAnsweredAsForAnUnknownUnit() throws Exception {
    for (String role : List.of(MEMBER, ADMIN)) {
      assertThat(refused(choice(unitId, racing, 0), manager, role))
          .isEqualTo(refused(choice(UUID.randomUUID(), racing, 0), manager, role));
      assertThat(refused(get(CHOICE, missionId, unitId), manager, role))
          .isEqualTo(refused(get(CHOICE, missionId, UUID.randomUUID()), manager, role));
    }
    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
  }

  @Test
  void anotherMemberOfTheRoster_isAnsweredAsForAnUnknownUnit_andTakesNoChoiceBack()
      throws Exception {
    choose(escort, 0).andExpect(status().isOk());

    assertThat(refused(get(CHOICE, missionId, unitId), wingman, MEMBER))
        .isEqualTo(refused(get(CHOICE, missionId, UUID.randomUUID()), wingman, MEMBER));
    assertThat(refused(choice(unitId, null, 1), wingman, MEMBER))
        .isEqualTo(refused(choice(UUID.randomUUID(), null, 1), wingman, MEMBER));
    assertThat(flown()).isEqualTo(new LoadoutChoice.Stored(escort));
  }

  @Test
  void aMissionTheCallerCannotSee_isAnsweredAsAnUnknownOne() throws Exception {
    jdbc.update("UPDATE mission SET is_internal = true WHERE id = ?", missionId);
    renew();
    User outsider = HangarFixtures.of(context).withTag("Out" + UUID.randomUUID()).user("outsider");
    String body = "{\"loadoutId\":null,\"choiceVersion\":0}";

    for (User caller : List.of(outsider, owner)) {
      assertThat(refused(json(put(CHOICE, missionId, unitId), body), caller, MEMBER))
          .isEqualTo(refused(json(put(CHOICE, UUID.randomUUID(), unitId), body), caller, MEMBER));
      assertThat(refused(get(CHOICE, missionId, unitId), caller, MEMBER))
          .isEqualTo(refused(get(CHOICE, UUID.randomUUID(), unitId), caller, MEMBER));
    }
  }

  @Test
  void aLoadoutOfAnotherShip_isAnsweredAsAnUnknownOne() throws Exception {
    UUID foreign = loadout(otherShip, "Foreign");

    assertThat(refused(choice(unitId, foreign, 0), owner, MEMBER))
        .isEqualTo(refused(choice(unitId, UUID.randomUUID(), 0), owner, MEMBER));
  }

  @Test
  void whileTheOwnerIsOffTheRoster_theChoiceStaysStored_andShowsNothing() throws Exception {
    choose(escort, 0).andExpect(status().isOk());

    asAdmin(() -> participants.removeParticipant(missionId, ownerRow));
    renew();

    assertThat(reader.of(missionId)).isEmpty();
    choose(racing, 1).andExpect(status().isNotFound());
    assertThat(shownMissions()).isEmpty();

    join(owner);
    assertThat(flown()).isEqualTo(new LoadoutChoice.Stored(escort));
  }

  @ParameterizedTest
  @ValueSource(strings = {"COMPLETED", "CANCELLED"})
  void aFinishedMission_takesNoChoice_andShowsNone(String finished) throws Exception {
    choose(escort, 0).andExpect(status().isOk());
    jdbc.update("UPDATE mission SET status = ? WHERE id = ?", finished, missionId);
    renew();

    choose(racing, 1)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MISSION_FINISHED"));

    assertThat(reader.of(missionId)).isEmpty();
    assertThat(shownMissions()).isEmpty();
  }

  @Test
  void aDormantLoadout_isNotChosen() throws Exception {
    jdbc.update(
        "DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", ship.getShipType().getId());
    renew();

    choose(escort, 0)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOADOUT_SHIP_TYPE_CARRIES_NONE"));
  }

  @Test
  void aChoice_andAnEditOfTheUnit_doNotCollide() throws Exception {
    long seen = unitVersion();
    choose(escort, 0).andExpect(status().isOk());

    editUnit(ship, "Bravo", seen).andExpect(status().isOk());
    choose(racing, 1).andExpect(status().isOk());

    assertThat(flown()).isEqualTo(new LoadoutChoice.Stored(racing));
  }

  @Test
  void anotherShip_removesTheChoice_forGood() throws Exception {
    choose(escort, 0).andExpect(status().isOk());

    editUnit(otherShip, "Alpha", unitVersion()).andExpect(status().isOk());
    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
    editUnit(ship, "Alpha", unitVersion()).andExpect(status().isOk());

    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
    choose(racing, 1).andExpect(status().isConflict());
    choose(racing, 2).andExpect(status().isOk());
  }

  @Test
  void aChoiceForAShipTheUnitNoLongerCarries_isNotShown() throws Exception {
    choose(escort, 0).andExpect(status().isOk());
    renew();
    jdbc.update("UPDATE mission_unit SET ship_id = ? WHERE id = ?", otherShip.getId(), unitId);
    renew();

    read(owner)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shipId").value(otherShip.getId().toString()))
        .andExpect(jsonPath("$.loadoutId").doesNotExist())
        .andExpect(jsonPath("$.choiceVersion").value(1));
  }

  @Test
  void deletingTheChosenLoadout_letsTheActiveOneCount() throws Exception {
    choose(escort, 0).andExpect(status().isOk());
    assertThat(shownMissions()).containsExactly("Aurora");

    loadouts.delete(owner.getId(), escort);
    renew();

    assertThat(flown()).isEqualTo(new LoadoutChoice.Active());
    assertThat(shownMissions()).isEmpty();
    assertThat(audits("LOADOUT_DELETED"))
        .containsExactly("entries=0 shared=false missionChoices=1");
    read(owner).andExpect(jsonPath("$.choiceVersion").value(2));
  }

  @Test
  void theReader_asksOnce_forAWholeMission() throws Exception {
    Mission mission = missions.findById(missionId).orElseThrow();
    for (int index = 0; index < 3; index++) {
      MissionUnit unit = new MissionUnit();
      unit.setName("Wing " + index);
      unit.setShip(otherShip);
      mission.addAssignedUnit(unit);
    }
    missions.saveAndFlush(mission);
    renew();

    StatementCounter.Measured<List<MissionShipLoadout>> read =
        StatementCounter.measured(() -> reader.of(missionId));

    assertThat(read.result()).hasSize(4);
    assertThat(read.statements()).isEqualTo(1);
  }

  private UUID join(User member) {
    asAdmin(
        () -> participants.addParticipant(missionId, member.getId(), null, null, null, null, null));
    renew();
    return missions.findById(missionId).orElseThrow().getParticipants().stream()
        .filter(row -> member.getId().equals(Objects.requireNonNull(row.getUser()).getId()))
        .map(MissionParticipant::getId)
        .findFirst()
        .orElseThrow();
  }

  private void asAdmin(Runnable work) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new TestingAuthenticationToken(manager.getId().toString(), "n/a", ADMIN));
    try {
      work.run();
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private void renew() {
    entityManager.flush();
    entityManager.clear();
  }

  private UUID loadout(Ship of, String name) {
    return loadouts.create(owner.getId(), of.getId(), new LoadoutCreateRequest(name, null)).id();
  }

  private LoadoutChoice flown() {
    renew();
    List<MissionShipLoadout> flown = reader.of(missionId);
    assertThat(flown).hasSize(1);
    assertThat(flown.getFirst().unitId()).isEqualTo(unitId);
    return flown.getFirst().choice();
  }

  private List<String> shownMissions() throws Exception {
    String body =
        mockMvc
            .perform(as(get("/api/v1/loadouts/ships/{id}", ship.getId()), owner, MEMBER))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.missions[*].missionName");
  }

  private long unitVersion() {
    renew();
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT version FROM mission_unit WHERE id = ?", Long.class, unitId));
  }

  private ResultActions editUnit(Ship assigned, String name, long version) throws Exception {
    return mockMvc.perform(
        as(
            json(
                put(UNIT, missionId, unitId),
                "{\"name\":\"%s\",\"shipId\":\"%s\",\"version\":%d}"
                    .formatted(name, assigned.getId(), version)),
            manager,
            ADMIN));
  }

  private ResultActions read(User caller) throws Exception {
    return mockMvc.perform(as(get(CHOICE, missionId, unitId), caller, MEMBER));
  }

  private ResultActions choose(@Nullable UUID loadout, long version) throws Exception {
    return mockMvc.perform(as(choice(unitId, loadout, version), owner, MEMBER));
  }

  private MockHttpServletRequestBuilder choice(UUID unit, @Nullable UUID loadout, long version) {
    String chosen = loadout == null ? "null" : "\"" + loadout + "\"";
    return json(
        put(CHOICE, missionId, unit),
        "{\"loadoutId\":%s,\"choiceVersion\":%d}".formatted(chosen, version));
  }

  private String refused(MockHttpServletRequestBuilder request, User caller, String role)
      throws Exception {
    String body =
        mockMvc
            .perform(as(request, caller, role))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return PER_REQUEST.matcher(body).replaceAll("");
  }

  private static MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request.contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private static MockHttpServletRequestBuilder as(
      MockHttpServletRequestBuilder request, User caller, String role) {
    return request.with(
        jwt()
            .jwt(token -> token.subject(caller.getId().toString()))
            .authorities(new SimpleGrantedAuthority(role)));
  }

  private List<String> audits(String type) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = ? AND target_user_id = ?"
            + " ORDER BY occurred_at, id",
        String.class,
        type,
        owner.getId());
  }
}
