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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One saved loadout reads the same on every surface: the part of every slot (REQ-LOADOUT-024) and
 * the values (REQ-LCALC-007).
 */
@SpringBootTest
@Transactional
class LoadoutSurfacesAgreeTest {

  private static final String DRIVE = "drive";
  private static final String GRID = "grid";
  private static final String LEFT_GUN = "nose/left";
  private static final String WING = "Wing";
  private static final String SPARE_SHIELD = "spare_shield";
  private static final double DRIVE_SPEED = 200_000_000;

  @Autowired private WebApplicationContext context;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private MissionRepository missions;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ActiveLoadoutService marks;
  @Autowired private LoadoutViewService editor;
  @Autowired private LoadoutCalculationService calculator;
  @Autowired private OutfitResolver outfits;
  @Autowired private ShipOutfitReader tradeRoutes;
  @Autowired private EntityManager entityManager;

  private final JsonMapper json = JsonMapper.builder().build();
  private MockMvc mockMvc;
  private EquipmentFixtures parts;
  private User owner;
  private Ship ship;
  private UUID missionId;
  private UUID drive;
  private UUID retiring;
  private UUID loadout;
  private LoadoutCalculationRequest sent;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String tag = "Agree" + UUID.randomUUID().toString().substring(0, 8);
    HangarFixtures hangar = HangarFixtures.of(context).withTag(tag);
    parts = new EquipmentFixtures(context, hangar);
    parts.dropPort("wing");
    drive = parts.item("Other drive", "QuantumDrive", 1);
    retiring = parts.item("Retiring gun", "WeaponGun", 2);
    final UUID factoryDrive = parts.item("Drive", "QuantumDrive", 1);
    final UUID grid = parts.item("Grid", "CargoGrid", 1);
    parts.shipPort(null, DRIVE, "QuantumDrive", 1, factoryDrive);
    parts.cargoPurpose(parts.shipPort(null, GRID, "CargoGrid", 1, grid), CargoPurpose.FREIGHT);
    parts.shipPort(null, SPARE_SHIELD, "Shield", 1, parts.shield);
    PartValueFixtures values = new PartValueFixtures(entityManager);
    values.gun(parts.gun, 10.0, 2.0, 600.0);
    values.gun(parts.otherGun, 30.0, 0.0, 300.0);
    values.gun(retiring, 50.0, 0.0, 300.0);
    values.stat(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 1000.0);
    values.quantumDrive(factoryDrive, DRIVE_SPEED / 2);
    values.quantumDrive(drive, DRIVE_SPEED);
    values.grid(grid, 12.0, false);

    Squadron unit = OrgUnitFixtures.persistedSquadron(squadrons, tag, null);
    owner = hangar.member("owner");
    OrgUnitFixtures.persistedMembership(
        memberships, owner, unit.getId(), MembershipRole.STAFFELLEITER);
    ship = hangar.ship(owner, parts.type, ownedBy(unit));
    missionId = missionOf(unit);
    loadout = flown();
    parts.retire(retiring);
    entityManager.flush();
    entityManager.clear();
  }

  @Test
  void editorCalculatorAndTradeRoute_nameTheSamePartInEverySlot() {
    Map<String, UUID> shown = new HashMap<>();
    Map<String, PartOrigin> origins = new HashMap<>();
    editor
        .view(owner.getId(), loadout)
        .slots()
        .forEach(slot -> {
          shown.put(slot.path(), itemOf(slot.part()));
          origins.put(slot.path(), slot.origin());
        });
    assertThat(shown)
        .containsEntry(NOSE, parts.otherTurret)
        .containsEntry(LEFT_GUN, parts.otherGun)
        .containsEntry("nose/right", null)
        .containsEntry(SHIELD, null)
        .containsEntry(WING, parts.gun)
        .containsEntry(DRIVE, drive);

    ResolvedOutfit outfit =
        outfits.resolve(Map.of(ship.getId(), new LoadoutChoice.Active()), _ -> true).getFirst();
    Map<String, UUID> counted = new HashMap<>();
    outfit.parts().forEach(part -> counted.put(part.slot().path(), part.slot().itemId()));
    shown.forEach((slot, part) -> assertThat(counted.get(slot)).as(slot).isEqualTo(part));

    LoadoutCalculationDto calculation = calculator.calculate(owner.getId(), ship.getId(), sent);
    List<SlotPartDto> calculated =
        Stream.of(
                calculation.values().damage().weapons().stream().map(LoadoutWeaponDto::part),
                calculation.values().defence().shields().stream().map(LoadoutShieldDto::part),
                calculation.values().travel().quantumDrives().stream()
                    .map(LoadoutQuantumDriveDto::part))
            .flatMap(parts -> parts)
            .toList();
    assertThat(calculated)
        .extracting(SlotPartDto::slot)
        .containsExactlyInAnyOrder(LEFT_GUN, WING, SPARE_SHIELD, DRIVE);
    assertThat(calculated)
        .allSatisfy(part -> assertThat(itemOf(part.part())).isEqualTo(shown.get(part.slot())));

    ShipOutfit route =
        tradeRoutes.read(Map.of(ship.getId(), new LoadoutChoice.Active())).get(ship.getId());
    assertThat(((ShipDrive.Known) route.drive()).gameItemId()).isEqualTo(shown.get(DRIVE));
    List<String> standIns =
        origins.entrySet().stream()
            .filter(slot -> slot.getValue() == PartOrigin.STAND_IN)
            .map(Map.Entry::getKey)
            .toList();
    assertThat(standIns).containsExactly(WING);
    assertThat(calculation.standIns()).extracting(SlotPartDto::slot).isEqualTo(standIns);
    assertThat(route.standIns()).extracting(StandInPart::slot).isEqualTo(standIns);
  }

  @Test
  void editorMissionAndUnitOverview_showTheSameValues() throws Exception {
    final JsonNode editorValues =
        read(post("/api/v1/loadouts/ships/{ship}/calculation", ship.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(sent)))
            .get("values");
    JsonNode missionShip = read(get("/api/v1/loadouts/missions/{mission}", missionId)).get(0);
    JsonNode missionValues =
        read(get(
                "/api/v1/loadouts/missions/{mission}/units/{unit}",
                missionId,
                missionShip.get("unitId").asString()))
            .at("/calculation/values");
    JsonNode unitShip =
        read(get("/api/v1/loadouts/unit-ships").param("shipTypeId", parts.type.getId().toString()))
            .get(0);
    JsonNode unitValues =
        read(get("/api/v1/loadouts/unit-ships/{ship}", ship.getId())).at("/calculation/values");

    assertThat(editorValues.at("/damage/nominalDps/value").isMissingNode()).isFalse();
    assertThat(missionValues).isEqualTo(editorValues);
    assertThat(unitValues).isEqualTo(editorValues);

    JsonNode line = unitShip.get("values");
    assertThat(missionShip.at("/line/values")).isEqualTo(line);
    assertThat(line.get("nominalDps")).isEqualTo(editorValues.at("/damage/nominalDps"));
    assertThat(line.get("beamDps")).isEqualTo(editorValues.at("/damage/beamDps"));
    assertThat(line.get("missiles")).isEqualTo(editorValues.at("/damage/missiles"));
    assertThat(line.get("shieldCapacity")).isEqualTo(editorValues.at("/defence/shieldCapacity"));
    assertThat(line.get("cargo")).isEqualTo(editorValues.at("/resources/cargo"));
    assertThat(line.get("quantumSpeed"))
        .isEqualTo(editorValues.at("/travel/quantumDrives/0/speed"));
    assertThat(line.get("quantumSpeed").asDouble()).isEqualTo(DRIVE_SPEED);
  }

  private UUID flown() {
    UUID id =
        loadouts.create(owner.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null)).id();
    sent =
        new LoadoutCalculationRequest(
            List.of(
                entry(NOSE, parts.otherTurret),
                entry(LEFT_GUN, parts.otherGun),
                entry(SHIELD, null),
                entry(WING, retiring),
                entry(DRIVE, drive)),
            List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP)));
    equipment.save(
        owner.getId(),
        id,
        new LoadoutEquipmentRequest(0L, sent.entries(), null, sent.assignments()));
    marks.change(owner.getId(), ship.getId(), new ActiveLoadoutRequest(id, 0L));
    return id;
  }

  private UUID missionOf(@NotNull Squadron unit) {
    Mission mission = new Mission();
    mission.setOwningOrgUnit(unit);
    mission.setName("Aurora");
    mission.setStatus("PLANNED");
    mission.setOwner(owner);
    MissionUnit crew = new MissionUnit();
    crew.setName("Alpha");
    crew.setShip(ship);
    crew.setShipType(parts.type);
    mission.addAssignedUnit(crew);
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(owner);
    mission.addParticipant(participant);
    return missions.saveAndFlush(mission).getId();
  }

  private static @Nullable UUID itemOf(@Nullable LoadoutPartDto part) {
    return part == null ? null : part.itemId();
  }

  private JsonNode read(@NotNull MockHttpServletRequestBuilder request) throws Exception {
    return json.readTree(
        mockMvc
            .perform(
                request.with(
                    jwt()
                        .jwt(token -> token.subject(owner.getId().toString()))
                        .authorities(
                            new SimpleGrantedAuthority(Roles.ROLE_PREFIX + Roles.KRT_MEMBER),
                            new SimpleGrantedAuthority(Permissions.HANGAR_READ))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }
}
