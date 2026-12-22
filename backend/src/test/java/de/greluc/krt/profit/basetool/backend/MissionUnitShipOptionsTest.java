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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionParticipantService;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionService;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionStructureService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Verifies the {@code GET /api/v1/missions/{id}/unit-ship-options} endpoint and the backing {@link
 * MissionStructureService#getSelectableUnitShips} logic: a unit's ship picker offers ships of every
 * registered participant regardless of OrgUnit except concept ships, excludes non-participants, and
 * retains ships already pinned to a unit even when their owner has left the roster.
 */
@SpringBootTest
@Transactional
@org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
class MissionUnitShipOptionsTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MissionService missionService;
  @Autowired private MissionParticipantService missionParticipantService;
  @Autowired private MissionStructureService missionStructureService;

  private ShipType shipType;
  private Mission mission;
  private Ship participantShipSameOrgUnit;
  private Ship participantShipOtherOrgUnit;
  private Ship nonParticipantShip;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

    Squadron iridium = squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow();
    Squadron otherOrgUnit =
        OrgUnitFixtures.persistedSquadron(squadronRepository, "Other Squadron", "OTH", null);

    shipType = new ShipType();
    shipType.setName("Fighter");
    shipType = shipTypeRepository.save(shipType);

    User participantA = saveUser("ship_opts_a");
    User participantB = saveUser("ship_opts_b");
    User nonParticipant = saveUser("ship_opts_c");

    participantShipSameOrgUnit = saveShip("A-Ship", participantA, iridium);
    participantShipOtherOrgUnit = saveShip("B-Ship", participantB, otherOrgUnit);
    nonParticipantShip = saveShip("C-Ship", nonParticipant, iridium);

    mission = new Mission();
    mission.setOwningOrgUnit(iridium);
    mission.setName("Ship Options Mission");
    mission.setStatus("PLANNED");
    mission = missionRepository.save(mission);

    missionParticipantService.addParticipant(
        mission.getId(), participantA.getId(), null, null, null, null, null);
    missionParticipantService.addParticipant(
        mission.getId(), participantB.getId(), null, null, null, null, null);
  }

  @Test
  void getSelectableUnitShips_includesParticipantShipsAcrossOrgUnits_excludesNonParticipants() {
    List<UUID> shipIds =
        missionStructureService.getSelectableUnitShips(mission.getId()).stream()
            .map(Ship::getId)
            .toList();

    assertTrue(
        shipIds.contains(participantShipSameOrgUnit.getId()),
        "ship of a same-OrgUnit participant must be offered");
    assertTrue(
        shipIds.contains(participantShipOtherOrgUnit.getId()),
        "ship of a cross-OrgUnit participant must be offered");
    assertFalse(
        shipIds.contains(nonParticipantShip.getId()),
        "ship of a non-participant must not be offered");
  }

  @Test
  void getSelectableUnitShips_includesParticipantShipWithoutAnyOrgUnit() {
    User orgUnitlessParticipant = saveUser("ship_opts_no_orgunit");
    Ship orgUnitlessShip = saveShip("E-Ship", orgUnitlessParticipant, null);
    missionParticipantService.addParticipant(
        mission.getId(), orgUnitlessParticipant.getId(), null, null, null, null, null);

    List<UUID> shipIds =
        missionStructureService.getSelectableUnitShips(mission.getId()).stream()
            .map(Ship::getId)
            .toList();

    assertTrue(
        shipIds.contains(orgUnitlessShip.getId()),
        "ship of a participant with no OrgUnit at all must still be offered");
  }

  @Test
  void getSelectableUnitShips_keepsAlreadyAssignedShipOfDepartedOwner() {
    User departed = saveUser("ship_opts_departed");
    Ship assignedShip = saveShip("D-Ship", departed, mission.getOwningOrgUnit());

    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName("Alpha");
    unit.setShipType(shipType);
    unit.setShip(assignedShip);
    mission.addAssignedUnit(unit);
    mission = missionRepository.save(mission);

    List<UUID> shipIds =
        missionStructureService.getSelectableUnitShips(mission.getId()).stream()
            .map(Ship::getId)
            .toList();

    assertTrue(
        shipIds.contains(assignedShip.getId()),
        "an already-assigned ship must be retained even if its owner is not a participant");
  }

  @Test
  void getSelectableUnitShips_leavesAParticipantsConceptShipOut() {
    ShipType javelin = conceptShipType();
    User participant =
        userRepository.findById(participantShipSameOrgUnit.getOwner().getId()).orElseThrow();
    Ship conceptShip = saveShip("Concept-Ship", participant, null, javelin);

    List<UUID> shipIds =
        missionStructureService.getSelectableUnitShips(mission.getId()).stream()
            .map(Ship::getId)
            .toList();

    assertFalse(shipIds.contains(conceptShip.getId()), "a concept ship never enters a mission");
    assertTrue(shipIds.contains(participantShipSameOrgUnit.getId()));
  }

  @Test
  void getSelectableUnitShips_keepsAConceptShipAUnitAlreadyCarries() {
    ShipType javelin = conceptShipType();
    User departed = saveUser("ship_opts_concept_holder");
    Ship conceptShip = saveShip("Held-Concept-Ship", departed, null, javelin);
    Mission held = missionRepository.findById(mission.getId()).orElseThrow();
    MissionUnit unit = new MissionUnit();
    unit.setMission(held);
    unit.setName("History");
    unit.setShipType(conceptShip.getShipType());
    unit.setShip(conceptShip);
    held.addAssignedUnit(unit);
    missionRepository.save(held);

    List<UUID> shipIds =
        missionStructureService.getSelectableUnitShips(mission.getId()).stream()
            .map(Ship::getId)
            .toList();

    assertTrue(
        shipIds.contains(conceptShip.getId()),
        "a unit's own concept ship stays selectable, so editing the unit keeps it");
  }

  @Test
  void getUnitShipOptionsEndpoint_asAdmin_returnsParticipantShipsExcludingNonParticipants()
      throws Exception {
    mockMvc
        .perform(
            get("/api/v1/missions/" + mission.getId() + "/unit-ship-options")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(Matchers.containsString(participantShipSameOrgUnit.getId().toString())))
        .andExpect(
            content()
                .string(Matchers.containsString(participantShipOtherOrgUnit.getId().toString())))
        .andExpect(
            content()
                .string(
                    Matchers.not(Matchers.containsString(nonParticipantShip.getId().toString()))));
  }

  @Test
  void unitShipOptions_carryOnlyWhatTheMissionPageShowsOfAShip() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/missions/" + mission.getId() + "/unit-ship-options")
                .with(callerWithRole(UUID.randomUUID(), "ROLE_ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(carriesOnlyMissionShipFields("$[0]"))
        .andExpect(carriesOnlyMissionShipFields("$[1]"));
  }

  @Test
  void aMissionReadByAMember_carriesOnlyWhatTheMissionPageShowsOfAnAssignedShip() throws Exception {
    missionStructureService.addUnitToMission(
        mission.getId(),
        "Alpha",
        null,
        participantShipSameOrgUnit.getId(),
        false,
        null,
        null,
        null);

    mockMvc
        .perform(
            get("/api/v1/missions/" + mission.getId())
                .with(
                    callerWithRole(
                        participantShipOtherOrgUnit.getOwner().getId(), "ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.assignedUnits[0].ship.id")
                .value(participantShipSameOrgUnit.getId().toString()))
        .andExpect(jsonPath("$.assignedUnits[0].ship.owner.effectiveName").value("ship_opts_a"))
        .andExpect(carriesOnlyMissionShipFields("$.assignedUnits[0].ship"));
  }

  @Test
  void aUnitWriteByAnAdmin_carriesOnlyWhatTheMissionPageShowsOfTheShip() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/missions/" + mission.getId() + "/units")
                .with(callerWithRole(UUID.randomUUID(), "ROLE_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Alpha\",\"isHighValueUnit\":false,\"shipId\":\""
                        + participantShipSameOrgUnit.getId()
                        + "\"}"))
        .andExpect(status().isOk())
        .andExpect(carriesOnlyMissionShipFields("$[0].ship"));
  }

  private static ResultMatcher carriesOnlyMissionShipFields(String shipPath) {
    return jsonPath(
        shipPath + ".keys()", Matchers.containsInAnyOrder("id", "shipType", "owner", "loaner"));
  }

  private static RequestPostProcessor callerWithRole(UUID subject, String role) {
    return jwt()
        .jwt(builder -> builder.subject(subject.toString()))
        .authorities(new SimpleGrantedAuthority(role));
  }

  private User saveUser(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username);
    return userRepository.save(user);
  }

  private Ship saveShip(String name, User owner, OrgUnit owningOrgUnit) {
    return saveShip(name, owner, owningOrgUnit, shipType);
  }

  private Ship saveShip(String name, User owner, OrgUnit owningOrgUnit, ShipType type) {
    Ship ship = new Ship();
    ship.setName(name);
    ship.setInsurance("10");
    ship.setOwner(owner);
    ship.setShipType(type);
    ship.setOwningOrgUnit(owningOrgUnit);
    return shipRepository.save(ship);
  }

  /**
   * Saves a ship type the override marks a concept ship; the override write clears the persistence
   * context.
   *
   * @return the saved concept ship type
   */
  private ShipType conceptShipType() {
    ShipType javelin = new ShipType();
    javelin.setName("Ship options concept Javelin");
    javelin.setP4kUuid(UUID.randomUUID());
    javelin = shipTypeRepository.saveAndFlush(javelin);
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        javelin.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    return shipTypeRepository.findById(javelin.getId()).orElseThrow();
  }
}
