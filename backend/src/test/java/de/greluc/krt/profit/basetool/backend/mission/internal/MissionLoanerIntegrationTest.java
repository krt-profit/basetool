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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarLoanerVisibility;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Loaners in missions end to end against Postgres (REQ-HANGAR-005, REQ-HANGAR-006,
 * REQ-MISSION-006): the unit-ship picker offers a participant's loaner beside their ships and marks
 * it, a unit takes a loaner's type and, without a name, the type's name, the owner hears of it in
 * the loaner wording, a loaner that ends or is hidden leaves the unit with its type and name and is
 * not assigned again when it returns or is shown, and a hidden loaner is offered nowhere
 * (REQ-HANGAR-044).
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
@WithMockUser(roles = "ADMIN")
class MissionLoanerIntegrationTest {

  private static final String TAG = "MissionLoaner" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private HangarService hangarService;
  @Autowired private HangarLoanerVisibility loanerVisibility;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionParticipantService missionParticipantService;
  @Autowired private MissionStructureService missionStructureService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private ShipType kraken;
  private ShipType polaris;
  private User ada;
  private Ship krakenShip;
  private Ship arrowShip;
  private Ship loaner;
  private UUID missionId;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    kraken = shipType("Kraken", false);
    polaris = shipType("Polaris", true);
    ShipType mustang = shipType("Mustang", true);
    ShipType arrow = shipType("Arrow", true);
    ada = user("ada");
    krakenShip = ship(ada, kraken);
    arrowShip = ship(ada, arrow);

    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    matrix.keep(new String[][] {{"Kraken", "Polaris"}, {"Mustang", "Arrow"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Mustang", mustang);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Arrow", arrow);
    loaner = loanerOf(ada, polaris);

    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName(TAG + " mission");
    mission.setStatus("PLANNED");
    missionId = missionRepository.save(mission).getId();
    missionParticipantService.addParticipant(missionId, ada.getId(), null, null, null, null, null);
    events.clear();
  }

  @Test
  void thePickerOffersAParticipantsLoanerBesideTheirShipsAndMarksIt_butNoConceptShip()
      throws Exception {
    List<UUID> offered =
        missionStructureService.getSelectableUnitShips(missionId).stream()
            .map(Ship::getId)
            .toList();

    assertThat(offered)
        .contains(arrowShip.getId(), loaner.getId())
        .doesNotContain(krakenShip.getId());
    mockMvc()
        .perform(
            get("/api/v1/missions/" + missionId + "/unit-ship-options")
                .with(
                    jwt()
                        .jwt(builder -> builder.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == '" + loaner.getId() + "')].loaner").value(true))
        .andExpect(jsonPath("$[?(@.id == '" + arrowShip.getId() + "')].loaner").value(false));
  }

  @Test
  void aUnitTakesTheLoanersTypeAndTypeName_andItsOwnerHearsOfTheLoaner() {
    MissionUnit unit = addUnitWith(loaner);

    assertThat(unit.getShip()).isNotNull();
    assertThat(unit.getShip().getId()).isEqualTo(loaner.getId());
    assertThat(unit.getShipType().getId()).isEqualTo(polaris.getId());
    assertThat(unit.getName()).as("a loaner has no name of its own").isEqualTo(polaris.getName());
    assertThat(notices(NotificationEventType.HANGAR_SHIP_ASSIGNED_TO_UNIT))
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("shipType", polaris.getName())
              .containsEntry("kindCode", "LOANER");
        });
  }

  @Test
  void swappingTheLoanerForAShipClearsTheLoanerNotice_andAnnouncesTheShipAsAShip() {
    MissionUnit unit = addUnitWith(loaner);
    events.clear();

    missionStructureService.updateMissionUnit(
        missionId, unit.getId(), null, "Escort", null, arrowShip.getId(), false, null, null, null);

    assertThat(notices(NotificationEventType.HANGAR_SHIP_UNASSIGNED_FROM_UNIT))
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.entityId()).isEqualTo(unit.getId());
          assertThat(notice.supersedeRecipients()).containsExactly(ada.getId());
        });
    assertThat(notices(NotificationEventType.HANGAR_SHIP_ASSIGNED_TO_UNIT))
        .singleElement()
        .satisfies(notice -> assertThat(notice.renderParams()).containsEntry("kindCode", "SHIP"));
  }

  @Test
  void aLoanerThatEndsLeavesTheUnitWithItsTypeAndName_andIsNotAssignedAgainOnItsReturn() {
    UUID unitId = addUnitWith(loaner).getId();
    events.clear();

    hangarService.deleteShip(ada.getId(), krakenShip.getId());

    assertThat(unitRow(unitId))
        .containsEntry("ship_id", null)
        .containsEntry("ship_type_id", polaris.getId())
        .containsEntry("name", polaris.getName());
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(
            notice -> assertThat(notice.renderParams()).containsEntry("causeCode", "LOANER_ENDED"));

    hangarService.addShip(
        ada.getId(),
        new ShipRequestDto(
            null, kraken.getId(), "LTI", null, false, null, null, ShipOrigin.PLEDGE));

    Ship returned = loanerOf(ada, polaris);
    assertThat(returned.getId())
        .as("a returning loaner starts afresh")
        .isNotEqualTo(loaner.getId());
    assertThat(unitRow(unitId)).containsEntry("ship_id", null);
  }

  @Test
  void aHiddenLoanerIsOfferedNowhere_andAUnitWriteRefusesIt() {
    loanerVisibility.setHidden(ada.getId(), loaner.getId(), true);

    assertThat(
            missionStructureService.getSelectableUnitShips(missionId).stream()
                .map(Ship::getId)
                .toList())
        .contains(arrowShip.getId())
        .doesNotContain(loaner.getId());
    assertThatThrownBy(() -> addUnitWith(loaner)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void hidingAnAssignedLoanerReleasesItsUnitWithTheGapNotice_andShowingItAssignsItNotAgain() {
    UUID unitId = addUnitWith(loaner).getId();
    events.clear();

    loanerVisibility.setHidden(ada.getId(), loaner.getId(), true);

    assertThat(unitRow(unitId))
        .containsEntry("ship_id", null)
        .containsEntry("ship_type_id", polaris.getId())
        .containsEntry("name", polaris.getName());
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams()).containsEntry("causeCode", "LOANER_HIDDEN"));

    loanerVisibility.setHidden(ada.getId(), loaner.getId(), false);

    assertThat(unitRow(unitId)).containsEntry("ship_id", null);
    assertThat(loanerOf(ada, polaris).getId())
        .as("the loaner's row stays while it is hidden")
        .isEqualTo(loaner.getId());
  }

  @Test
  void hidingALoanerReleasesItFromAFinishedMissionToo_withoutANotice() {
    UUID unitId = addUnitWith(loaner).getId();
    entityManager.flush();
    jdbc.update("UPDATE mission SET status = 'COMPLETED' WHERE id = ?", missionId);
    entityManager.clear();
    events.clear();

    loanerVisibility.setHidden(ada.getId(), loaner.getId(), true);

    assertThat(unitRow(unitId)).containsEntry("ship_id", null);
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION)).isEmpty();
  }

  private MissionUnit addUnitWith(@NotNull Ship ship) {
    Mission mission =
        missionStructureService.addUnitToMission(
            missionId, null, null, ship.getId(), false, null, null, null);
    return mission.getAssignedUnits().stream()
        .filter(unit -> unit.getShip() != null && unit.getShip().getId().equals(ship.getId()))
        .findFirst()
        .orElseThrow();
  }

  private Map<String, Object> unitRow(@NotNull UUID unitId) {
    entityManager.flush();
    return jdbc.queryForMap(
        "SELECT ship_id, ship_type_id, name FROM mission_unit WHERE id = ?", unitId);
  }

  private Ship loanerOf(@NotNull User member, @NotNull ShipType type) {
    entityManager.flush();
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin = 'LOANER'",
            UUID.class,
            member.getId(),
            type.getId());
    return shipRepository.findById(Objects.requireNonNull(id)).orElseThrow();
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private MockMvc mockMvc() {
    return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-" + name);
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }
}
