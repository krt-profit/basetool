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

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystemRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.FinanceType;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.model.*;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.repository.*;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Transactional
class FeatureExpansionTest {

  @Autowired private SquadronRepository squadronRepository;

  @Autowired private JdbcTemplate jdbc;

  private Squadron iridium;

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @Autowired private LocationRepository locationRepository;

  @Autowired private ShipRepository shipRepository;

  @Autowired private ShipTypeRepository shipTypeRepository;

  @Autowired private MissionRepository missionRepository;

  @Autowired private MissionParticipantRepository missionParticipantRepository;

  @Autowired private UserRepository userRepository;

  @Autowired private OrgUnitMembershipRepository orgUnitMembershipRepository;

  @Autowired private ManufacturerRepository manufacturerRepository;

  @Autowired private StarSystemRepository starSystemRepository;

  private final JsonMapper objectMapper = JsonMapper.builder().build();

  private User officerUser;
  private User normalUser;
  private User otherUser;
  private ShipType fighter;
  private Location stanton;

  @BeforeEach
  void setUp() {
    iridium = squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow();
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

    officerUser = new User();
    officerUser.setId(UUID.randomUUID());
    officerUser.setUsername("officerExp");
    userRepository.save(officerUser);
    saveIridiumMembership(officerUser);

    normalUser = new User();
    normalUser.setId(UUID.randomUUID());
    normalUser.setUsername("normalExp");
    userRepository.save(normalUser);
    saveIridiumMembership(normalUser);

    otherUser = new User();
    otherUser.setId(UUID.randomUUID());
    otherUser.setUsername("otherExp");
    userRepository.save(otherUser);
    saveIridiumMembership(otherUser);

    Manufacturer aegis = new Manufacturer();
    aegis.setName("Aegis");
    aegis.setAbbreviation("AGS");
    manufacturerRepository.save(aegis);

    fighter = new ShipType();
    fighter.setP4kUuid(UUID.randomUUID());
    fighter.setName("FighterExp");
    fighter.setManufacturer(aegis);
    fighter = shipTypeRepository.save(fighter);

    StarSystem stantonSys = new StarSystem();
    stantonSys.setName("Stanton System");
    stantonSys = starSystemRepository.save(stantonSys);

    stanton = new Location();
    stanton.setName("Stanton");
    stanton = locationRepository.save(TestPlaces.onOwnObject(stanton, jdbc));
  }

  /**
   * Post-R9 D3 (V101): the user's home Staffel lives in org_unit_membership — anchoring the fixture
   * to IRIDIUM via a membership row is the only way for the owner resolver to find a Staffel link.
   */
  private void saveIridiumMembership(User u) {
    OrgUnitMembership m = new OrgUnitMembership();
    m.setId(new OrgUnitMembershipId(u.getId(), Squadron.IRIDIUM_ID));
    m.setUser(u);
    m.setJoinedAt(Instant.now());
    orgUnitMembershipRepository.save(m);
  }

  @Test
  void testLocationCrud_Officer_Forbidden() throws Exception {
    Location seeded = new Location();
    seeded.setName("Terra");
    seeded = locationRepository.save(TestPlaces.onOwnObject(seeded, jdbc));
    locationRepository.flush();
    UUID seededId = seeded.getId();
    long countBefore = locationRepository.count();

    UUID node = TestPlaces.visibleNode(jdbc);
    StoragePlaceCreateRequest toCreate =
        new StoragePlaceCreateRequest(
            "Terra Prime", null, false, false, node, TestPlaces.guidOf(jdbc, node));
    mockMvc
        .perform(
            post("/api/v1/locations")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                            new SimpleGrantedAuthority("ROLE_MISSION_MANAGER"),
                            new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
                            new OrgUnitContextualAuthority("MISSION_MANAGER", Squadron.IRIDIUM_ID)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(toCreate)))
        .andExpect(status().isForbidden());
    assertEquals(countBefore, locationRepository.count());

    Location updatePayload = new Location();
    updatePayload.setId(seededId);
    updatePayload.setName("Terra Prime");
    mockMvc
        .perform(
            put("/api/v1/locations/" + seededId)
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                            new SimpleGrantedAuthority("ROLE_MISSION_MANAGER"),
                            new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
                            new OrgUnitContextualAuthority("MISSION_MANAGER", Squadron.IRIDIUM_ID)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updatePayload)))
        .andExpect(status().isForbidden());
    Location afterPut = locationRepository.findById(seededId).orElseThrow();
    assertEquals("Terra", afterPut.getName());

    mockMvc
        .perform(
            delete("/api/v1/locations/" + seededId)
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(officerUser.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                            new SimpleGrantedAuthority("ROLE_MISSION_MANAGER"),
                            new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
                            new OrgUnitContextualAuthority(
                                "MISSION_MANAGER", Squadron.IRIDIUM_ID))))
        .andExpect(status().isForbidden());
    assertTrue(locationRepository.findById(seededId).isPresent());
  }

  @Test
  void testShipWithLocation() throws Exception {
    ShipRequestDto req =
        new ShipRequestDto(
            "Located Ship",
            fighter.getId(),
            "LTI",
            stanton.getId(),
            false,
            null,
            null,
            ShipOrigin.PLEDGE);

    String response =
        mockMvc
            .perform(
                post("/api/v1/hangar/ships")
                    .with(
                        jwt()
                            .jwt(builder -> builder.subject(normalUser.getId().toString()))
                            .authorities(new SimpleGrantedAuthority("HANGAR_WRITE")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    ShipDto savedShip = objectMapper.readValue(response, ShipDto.class);
    assertNotNull(savedShip.location());
    assertEquals(stanton.getId(), savedShip.location().id());
  }

  @Test
  void testSubMission() throws Exception {
    Mission parent = new Mission();
    parent.setOwningOrgUnit(iridium);
    parent.setName("Parent Mission");
    parent = missionRepository.save(parent);

    String subJson =
        String.format("{\"name\": \"Sub Mission\", \"status\": \"PLANNED\", \"version\": 0}");

    String response =
        mockMvc
            .perform(
                post("/api/v1/missions/" + parent.getId() + "/sub-missions")
                    .with(
                        jwt()
                            .jwt(builder -> builder.subject(officerUser.getId().toString()))
                            .authorities(
                                new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                                new SimpleGrantedAuthority("ROLE_MISSION_MANAGER"),
                                new SimpleGrantedAuthority("ROLE_LOGISTICIAN"),
                                new OrgUnitContextualAuthority(
                                    "MISSION_MANAGER", Squadron.IRIDIUM_ID)))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(subJson))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    de.greluc.krt.profit.basetool.backend.mission.api.MissionDto savedSub =
        objectMapper.readValue(
            response, de.greluc.krt.profit.basetool.backend.mission.api.MissionDto.class);
    Mission fromDb = missionRepository.findById(savedSub.id()).orElseThrow();
    assertEquals(parent.getId(), fromDb.getParent().getId());
  }

  @Test
  void testMissionFinance() throws Exception {
    Mission mission = new Mission();
    mission.setOwningOrgUnit(iridium);
    mission.setName("Finance Mission");
    mission = missionRepository.save(mission);

    MissionParticipant participant = new MissionParticipant();
    participant.setMission(mission);
    participant.setUser(normalUser);
    participant = missionParticipantRepository.save(participant);

    de.greluc.krt.profit.basetool.backend.mission.internal.MissionFinanceEntryCreateDto req =
        new de.greluc.krt.profit.basetool.backend.mission.internal.MissionFinanceEntryCreateDto(
            mission.getId(),
            participant.getId(),
            "Fuel",
            FinanceType.EXPENSE,
            new BigDecimal("50.00"));

    String response =
        mockMvc
            .perform(
                post("/api/v1/missions/{missionId}/finance-entries", mission.getId())
                    .with(
                        jwt()
                            .jwt(builder -> builder.subject(normalUser.getId().toString()))
                            .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto entryDto =
        objectMapper.readValue(
            response,
            de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto.class);
    assertEquals(new BigDecimal("50.00"), entryDto.amount());
    assertEquals(FinanceType.EXPENSE, entryDto.type());

    mockMvc
        .perform(
            delete(
                    "/api/v1/missions/{missionId}/finance-entries/{entryId}",
                    mission.getId(),
                    entryDto.id())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(normalUser.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isNoContent());
  }

  @Test
  void testMissionFinance_OtherUser_Forbidden() throws Exception {
    Mission mission = new Mission();
    mission.setOwningOrgUnit(iridium);
    mission.setName("Finance Mission 2");
    mission = missionRepository.save(mission);

    MissionParticipant participant = new MissionParticipant();
    participant.setMission(mission);
    participant.setUser(normalUser);
    missionParticipantRepository.save(participant);

    MissionParticipant otherParticipant = new MissionParticipant();
    otherParticipant.setMission(mission);
    otherParticipant.setUser(otherUser);
    otherParticipant = missionParticipantRepository.save(otherParticipant);

    de.greluc.krt.profit.basetool.backend.mission.internal.MissionFinanceEntryCreateDto reqOther =
        new de.greluc.krt.profit.basetool.backend.mission.internal.MissionFinanceEntryCreateDto(
            mission.getId(),
            otherParticipant.getId(),
            "Snacks",
            FinanceType.EXPENSE,
            new BigDecimal("10.00"));

    String response =
        mockMvc
            .perform(
                post("/api/v1/missions/{missionId}/finance-entries", mission.getId())
                    .with(
                        jwt()
                            .jwt(builder -> builder.subject(otherUser.getId().toString()))
                            .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(reqOther)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto entryDto =
        objectMapper.readValue(
            response,
            de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto.class);

    mockMvc
        .perform(
            delete(
                    "/api/v1/missions/{missionId}/finance-entries/{entryId}",
                    mission.getId(),
                    entryDto.id())
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(normalUser.getId().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isForbidden());
  }
}
