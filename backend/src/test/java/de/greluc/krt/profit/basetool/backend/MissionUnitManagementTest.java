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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException;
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
import de.greluc.krt.profit.basetool.backend.model.*;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.repository.*;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
class MissionUnitManagementTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;
  @Autowired private MissionRepository missionRepository;

  @Autowired
  private de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository squadronRepository;

  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private MissionService missionService;
  @Autowired private MissionParticipantService missionParticipantService;
  @Autowired private MissionStructureService missionStructureService;

  private User officerUser;
  private Mission mission;
  private Ship ship;
  private MissionUnit unit;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

    officerUser = new User();
    officerUser.setId(UUID.randomUUID());
    officerUser.setUsername("officer_unit_mgmt");
    userRepository.save(officerUser);

    ShipType st = new ShipType();
    st.setP4kUuid(UUID.randomUUID());
    st.setName("Fighter");
    shipTypeRepository.save(st);

    ship = new Ship();
    ship.setName("Test Ship");
    ship.setOwner(officerUser);
    ship.setShipType(st);
    ship.setInsurance("LTI");
    shipRepository.save(ship);

    mission =
        missionService.createMission(
            new de.greluc.krt.profit.basetool.backend.mission.internal.CreateMissionRequest(
                "Test Mission Unit Mgmt",
                null,
                null,
                "PLANNED",
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null));

    mission.setOwningOrgUnit(
        squadronRepository
            .findById(de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron.IRIDIUM_ID)
            .orElseThrow());
    mission = missionRepository.save(mission);

    missionParticipantService.addParticipant(
        mission.getId(), officerUser.getId(), null, null, null, null, null);

    mission =
        missionStructureService.addUnitToMission(
            mission.getId(), "Initial Unit", st.getId(), ship.getId(), false, 123.45, null, null);
    unit = mission.getAssignedUnits().iterator().next();
  }

  @Test
  void testUpdateUnit_Officer_Allowed() throws Exception {
    String updateJson =
        String.format(
            "{\"name\": \"Updated Unit\", \"shipTypeId\": \"%s\", \"shipId\": \"%s\","
                + " \"highValueUnit\": true, \"frequency\": 111.11}",
            unit.getShipType().getId(), ship.getId());

    mockMvc
        .perform(
            put("/api/v1/missions/" + mission.getId() + "/units/" + unit.getId())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_OFFICER"),
                            new OrgUnitContextualAuthority(
                                "MISSION_MANAGER",
                                de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron
                                    .IRIDIUM_ID),
                            new SimpleGrantedAuthority("USER_MANAGE"),
                            new SimpleGrantedAuthority("MISSION_MANAGE"),
                            new SimpleGrantedAuthority("HANGAR_MANAGE"),
                            new SimpleGrantedAuthority("REFINERY_MANAGE")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateJson))
        .andExpect(status().isOk());

    Mission updatedMission = missionRepository.findById(mission.getId()).orElseThrow();
    MissionUnit updatedUnit = updatedMission.getAssignedUnits().iterator().next();

    org.junit.jupiter.api.Assertions.assertEquals("Updated Unit", updatedUnit.getName());
    org.junit.jupiter.api.Assertions.assertTrue(updatedUnit.isHighValueUnit());
    org.junit.jupiter.api.Assertions.assertEquals(111.11, updatedUnit.getFrequency());
  }

  @Test
  void testDeleteUnit_Officer_Allowed() throws Exception {
    mockMvc
        .perform(
            delete("/api/v1/missions/" + mission.getId() + "/units/" + unit.getId())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_OFFICER"),
                            new OrgUnitContextualAuthority(
                                "MISSION_MANAGER",
                                de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron
                                    .IRIDIUM_ID),
                            new SimpleGrantedAuthority("USER_MANAGE"),
                            new SimpleGrantedAuthority("MISSION_MANAGE"),
                            new SimpleGrantedAuthority("HANGAR_MANAGE"),
                            new SimpleGrantedAuthority("REFINERY_MANAGE"))))
        .andExpect(status().isNoContent());

    Mission updatedMission = missionRepository.findById(mission.getId()).orElseThrow();
    assertFalse(
        updatedMission.getAssignedUnits().stream().anyMatch(u -> u.getId().equals(unit.getId())));
  }

  @Test
  void testAddUnit_ShipOwnerNotParticipant_Rejected() {
    Ship outsiderShip = shipOwnedByNonParticipant();

    assertThrows(
        IllegalArgumentException.class,
        () ->
            missionStructureService.addUnitToMission(
                mission.getId(),
                "Outsider Unit",
                outsiderShip.getShipType().getId(),
                outsiderShip.getId(),
                false,
                null,
                null,
                null));
  }

  @Test
  void testAddUnit_ShipOwnerIsParticipant_Allowed() {
    Mission updated =
        missionStructureService.addUnitToMission(
            mission.getId(),
            "Participant Unit",
            ship.getShipType().getId(),
            ship.getId(),
            false,
            null,
            null,
            null);

    assertTrue(
        updated.getAssignedUnits().stream()
            .anyMatch(u ->
                "Participant Unit".equals(u.getName())
                    && u.getShip() != null
                    && ship.getId().equals(u.getShip().getId())));
  }

  @Test
  void testUpdateUnit_ChangeToShipOfNonParticipant_Rejected() {
    Ship outsiderShip = shipOwnedByNonParticipant();

    assertThrows(
        IllegalArgumentException.class,
        () ->
            missionStructureService.updateMissionUnit(
                mission.getId(),
                unit.getId(),
                null,
                "Initial Unit",
                outsiderShip.getShipType().getId(),
                outsiderShip.getId(),
                false,
                null,
                null,
                null));
  }

  @Test
  void testUpdateUnit_KeepsExistingShipAfterOwnerLeftMission_Allowed() {
    UUID participantId =
        missionRepository.findById(mission.getId()).orElseThrow().getParticipants().stream()
            .filter(p -> p.getUser() != null && p.getUser().getId().equals(officerUser.getId()))
            .findFirst()
            .orElseThrow()
            .getId();
    missionParticipantService.removeParticipant(mission.getId(), participantId);

    missionStructureService.updateMissionUnit(
        mission.getId(),
        unit.getId(),
        null,
        "Renamed Unit",
        ship.getShipType().getId(),
        ship.getId(),
        false,
        222.22,
        null,
        null);

    MissionUnit reloaded =
        missionRepository.findById(mission.getId()).orElseThrow().getAssignedUnits().stream()
            .filter(u -> u.getId().equals(unit.getId()))
            .findFirst()
            .orElseThrow();
    assertEquals("Renamed Unit", reloaded.getName());
    assertNotNull(reloaded.getShip());
    assertEquals(ship.getId(), reloaded.getShip().getId());
  }

  /** A blank display name derives the stored unit name from the assigned ship (mock: optional). */
  @Test
  void testAddUnit_BlankName_DerivesNameFromShip() {
    Mission updated =
        missionStructureService.addUnitToMission(
            mission.getId(),
            "  ",
            ship.getShipType().getId(),
            ship.getId(),
            false,
            null,
            null,
            null);

    MissionUnit created =
        updated.getAssignedUnits().stream()
            .filter(u -> !u.getId().equals(unit.getId()))
            .findFirst()
            .orElseThrow();
    assertEquals(
        ship.getName(),
        created.getName(),
        "blank display name must derive the stored name from the assigned ship");
  }

  /** A blank display name with only a ship type derives the name from the type. */
  @Test
  void testAddUnit_BlankName_DerivesNameFromShipType() {
    Mission updated =
        missionStructureService.addUnitToMission(
            mission.getId(), null, ship.getShipType().getId(), null, false, null, null, null);

    MissionUnit created =
        updated.getAssignedUnits().stream()
            .filter(u -> !u.getId().equals(unit.getId()))
            .findFirst()
            .orElseThrow();
    assertEquals(
        ship.getShipType().getName(),
        created.getName(),
        "blank display name must fall back to the ship type name");
  }

  /** A unit typed without a ship by a type the game files do not list is refused (REQ-P4K-080). */
  @Test
  void aUnitTypedByATypeTheGameFilesDoNotList_isRefused() {
    ShipType concept = conceptShipType();

    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.addUnitToMission(
                mission.getId(), "Concept unit", concept.getId(), null, false, null, null, null));
    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.updateMissionUnit(
                mission.getId(),
                unit.getId(),
                null,
                "Initial Unit",
                concept.getId(),
                null,
                false,
                null,
                null,
                null));
  }

  /**
   * A unit typed without a ship by a type the override marks a concept ship is refused, though the
   * game files list it (REQ-P4K-081).
   */
  @Test
  void aUnitTypedByAConceptShip_isRefused() {
    ShipType javelin = new ShipType();
    javelin.setName("Unit management concept Javelin");
    javelin.setP4kUuid(UUID.randomUUID());
    javelin = shipTypeRepository.saveAndFlush(javelin);
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        javelin.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    UUID javelinId = javelin.getId();

    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.addUnitToMission(
                mission.getId(), "Concept unit", javelinId, null, false, null, null, null));
  }

  /** A unit keeping a type the game files do not list stays editable (REQ-P4K-080). */
  @Test
  void aUnitKeepingATypeTheGameFilesDoNotList_staysEditable() {
    ShipType concept = conceptShipType();
    unit.setShip(null);
    unit.setShipType(concept);

    Mission updated =
        missionStructureService.updateMissionUnit(
            mission.getId(),
            unit.getId(),
            null,
            "Renamed concept unit",
            concept.getId(),
            null,
            false,
            null,
            null,
            null);

    MissionUnit kept =
        updated.getAssignedUnits().stream()
            .filter(u -> u.getId().equals(unit.getId()))
            .findFirst()
            .orElseThrow();
    assertEquals(concept.getId(), kept.getShipType().getId());
    assertEquals("Renamed concept unit", kept.getName());
  }

  /**
   * A unit refuses a ship of a concept type, whether the write names the type or takes it from the
   * ship, on add and on update (REQ-P4K-080).
   */
  @Test
  void aUnitGivenAShipOfAConceptType_isRefused() {
    Ship javelin = participantShip(markedConceptShip());
    UUID typeId = javelin.getShipType().getId();
    UUID missionId = mission.getId();
    UUID unitId = unit.getId();

    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.addUnitToMission(
                missionId, "Concept unit", null, javelin.getId(), false, null, null, null));
    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.addUnitToMission(
                missionId, "Concept unit", typeId, javelin.getId(), false, null, null, null));
    assertThrows(
        ShipTypeNotOfferedException.class,
        () ->
            missionStructureService.updateMissionUnit(
                missionId,
                unitId,
                null,
                "Initial Unit",
                typeId,
                javelin.getId(),
                false,
                null,
                null,
                null));
  }

  /**
   * A unit that keeps its ship of a concept type, as a finished mission does, stays editable
   * (REQ-P4K-080).
   */
  @Test
  void aUnitKeepingItsShipOfAConceptType_staysEditable() {
    Ship javelin = participantShip(markedConceptShip());
    MissionUnit held = managedUnit();
    held.setShip(javelin);
    held.setShipType(javelin.getShipType());

    MissionUnit kept =
        unitOf(
            missionStructureService.updateMissionUnit(
                mission.getId(),
                unit.getId(),
                null,
                "Renamed concept unit",
                javelin.getShipType().getId(),
                javelin.getId(),
                false,
                null,
                null,
                null));

    assertEquals(javelin.getId(), kept.getShip().getId());
    assertEquals("Renamed concept unit", kept.getName());
  }

  /**
   * A unit that keeps a type the override marks a concept ship stays editable, and a ship of a type
   * missions take retypes it (REQ-P4K-080).
   */
  @Test
  void aUnitOfAConceptType_staysEditable_andTakesTheTypeOfAShipAssignedToIt() {
    ShipType javelin = markedConceptShip();
    MissionUnit held = managedUnit();
    held.setShip(null);
    held.setShipType(javelin);

    MissionUnit kept =
        unitOf(
            missionStructureService.updateMissionUnit(
                mission.getId(),
                unit.getId(),
                null,
                "Concept unit",
                javelin.getId(),
                null,
                false,
                null,
                null,
                null));
    assertEquals(javelin.getId(), kept.getShipType().getId());

    MissionUnit retyped =
        unitOf(
            missionStructureService.updateMissionUnit(
                mission.getId(),
                unit.getId(),
                null,
                "Concept unit",
                ship.getShipType().getId(),
                ship.getId(),
                false,
                null,
                null,
                null));
    assertEquals(ship.getShipType().getId(), retyped.getShipType().getId());
    assertEquals(ship.getId(), retyped.getShip().getId());
  }

  /**
   * Loads the test's unit into the persistence context, which the override write cleared.
   *
   * @return the managed unit
   */
  private MissionUnit managedUnit() {
    return unitOf(missionRepository.findById(mission.getId()).orElseThrow());
  }

  /**
   * Saves a ship type the game files list and the override marks a concept ship; the override write
   * clears the persistence context.
   *
   * @return the saved concept ship type
   */
  private ShipType markedConceptShip() {
    ShipType javelin = new ShipType();
    javelin.setName("Unit management concept Javelin " + UUID.randomUUID());
    javelin.setP4kUuid(UUID.randomUUID());
    javelin = shipTypeRepository.saveAndFlush(javelin);
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        javelin.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    return shipTypeRepository.findById(javelin.getId()).orElseThrow();
  }

  /**
   * Saves a ship of the registered participant.
   *
   * @param shipType the ship's type
   * @return the saved ship
   */
  private Ship participantShip(ShipType shipType) {
    Ship participantShip = new Ship();
    participantShip.setName("Participant concept ship");
    participantShip.setOwner(userRepository.findById(officerUser.getId()).orElseThrow());
    participantShip.setShipType(shipType);
    participantShip.setInsurance("LTI");
    return shipRepository.save(participantShip);
  }

  /**
   * Finds the test's unit in a mission an edit returned.
   *
   * @param updated the mission after the edit
   * @return the unit
   */
  private MissionUnit unitOf(Mission updated) {
    return updated.getAssignedUnits().stream()
        .filter(u -> u.getId().equals(unit.getId()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Saves a ship type only UEX lists, which the pickers do not offer.
   *
   * @return the ship type
   */
  private ShipType conceptShipType() {
    ShipType concept = new ShipType();
    concept.setName("Unit management concept ship");
    return shipTypeRepository.save(concept);
  }

  /** Without name, ship, and ship type there is nothing to call the unit — rejected. */
  @Test
  void testAddUnit_BlankNameWithoutShipOrType_Rejected() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            missionStructureService.addUnitToMission(
                mission.getId(), " ", null, null, false, null, null, null));
  }

  /** Responsible person and note round-trip; the note is trimmed and blank collapses to null. */
  @Test
  void testAddUnit_ResponsibleAndNote_Persisted() {
    Mission updated =
        missionStructureService.addUnitToMission(
            mission.getId(),
            "Responsible Unit",
            null,
            null,
            false,
            null,
            officerUser.getId(),
            "  Eskorte, Gruppe 1  ");

    MissionUnit created =
        updated.getAssignedUnits().stream()
            .filter(u -> "Responsible Unit".equals(u.getName()))
            .findFirst()
            .orElseThrow();
    assertNotNull(created.getResponsibleUser(), "explicit responsible must be stored");
    assertEquals(officerUser.getId(), created.getResponsibleUser().getId());
    assertEquals("Eskorte, Gruppe 1", created.getNote(), "note must be trimmed");

    Mission cleared =
        missionStructureService.updateMissionUnit(
            mission.getId(),
            created.getId(),
            null,
            "Responsible Unit",
            null,
            null,
            false,
            null,
            null,
            "   ");
    MissionUnit reloaded =
        cleared.getAssignedUnits().stream()
            .filter(u -> u.getId().equals(created.getId()))
            .findFirst()
            .orElseThrow();
    assertEquals(null, reloaded.getResponsibleUser(), "responsible must be clearable");
    assertEquals(null, reloaded.getNote(), "blank note must collapse to null");
  }

  /**
   * Persists a ship owned by a freshly created user who is not a participant of the mission under
   * test, reusing the {@code ship} field's ship type so the ship-to-type match still holds.
   *
   * @return the saved ship whose owner is absent from the mission roster
   */
  private Ship shipOwnedByNonParticipant() {
    User outsider = new User();
    outsider.setId(UUID.randomUUID());
    outsider.setUsername("outsider_" + UUID.randomUUID());
    userRepository.save(outsider);

    Ship outsiderShip = new Ship();
    outsiderShip.setName("Outsider Ship");
    outsiderShip.setOwner(outsider);
    outsiderShip.setShipType(ship.getShipType());
    outsiderShip.setInsurance("LTI");
    return shipRepository.save(outsiderShip);
  }
}
