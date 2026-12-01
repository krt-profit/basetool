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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.hibernate.Hibernate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A mission unit write takes the unit's type, and checks a named type against the ship's, from the
 * ship as it reads after locking it, so a retype committed after its transaction loaded the ship
 * counts although the persistence context still holds the ship with its former type (REQ-P4K-080);
 * its share lock still makes a retype that comes second wait (REQ-HANGAR-006). The owner's
 * assignment notice names the type as the database holds it, so a rename committed after the
 * transaction loaded the type counts too (REQ-HANGAR-005).
 *
 * <p>The ship, its two types and its owner are committed, so another transaction can retype the
 * ship or rename its type, and removed after each test; the mission and the unit write run in one
 * transaction that rolls back.
 */
@SpringBootTest
@RecordApplicationEvents
@WithMockUser(roles = "ADMIN")
class MissionUnitShipTypeReadIntegrationTest {

  private static final String TAG = "UnitTypeRead" + UUID.randomUUID().toString().substring(0, 8);

  /** PostgreSQL's SQL state for a {@code NOWAIT} lock another transaction holds. */
  private static final String LOCK_NOT_AVAILABLE = "55P03";

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private ApplicationContext context;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionParticipantService missionParticipantService;
  @Autowired private MissionStructureService missionStructureService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  private ShipType formerType;
  private ShipType currentType;
  private User owner;
  private UUID shipId;

  @BeforeEach
  void commitShip() {
    HangarFixtures seed = HangarFixtures.of(context).withTag(TAG).withCommitted(committed);
    formerType = seed.shipType("Cutlass", true);
    currentType = seed.shipType("Constellation", true);
    owner = seed.user("owner");
    shipId = seed.ship(owner, formerType).getId();
  }

  @Test
  void aNewUnitTakesTheTypeOfTheLockedShip() {
    MissionUnit unit = afterARetypeTheTransactionMissed(missionId -> addUnit(missionId, null));

    assertThat(unit.getShipType().getId()).isEqualTo(currentType.getId());
  }

  @Test
  void aNewUnitNamingTheShipsFormerTypeIsRefused() {
    assertThatThrownBy(() ->
            afterARetypeTheTransactionMissed(missionId -> addUnit(missionId, formerType.getId())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Ship does not match the specified ShipType");
  }

  @Test
  void aNewUnitNamingTheShipsCurrentTypeIsAccepted() {
    MissionUnit unit =
        afterARetypeTheTransactionMissed(missionId -> addUnit(missionId, currentType.getId()));

    assertThat(unit.getShipType().getId()).isEqualTo(currentType.getId());
  }

  @Test
  void anEditedUnitTakesTheTypeOfTheLockedShip() {
    MissionUnit unit =
        afterARetypeTheTransactionMissed(missionId -> {
          UUID unitId =
              unitOf(
                      missionStructureService.addUnitToMission(
                          missionId, "Escort", null, null, false, null, null, null))
                  .getId();
          return unitOf(
              missionStructureService.updateMissionUnit(
                  missionId, unitId, null, "Escort", null, shipId, false, null, null, null));
        });

    assertThat(unit.getShipType().getId()).isEqualTo(currentType.getId());
  }

  @Test
  void aRetypeThatComesSecondWaitsForTheUnitWrite() {
    afterARetypeTheTransactionMissed(missionId -> {
      MissionUnit unit = addUnit(missionId, null);
      assertThatThrownBy(() ->
              inAnotherTransaction(() ->
                  jdbc.queryForObject(
                      "SELECT id FROM ship WHERE id = ? FOR NO KEY UPDATE NOWAIT",
                      UUID.class,
                      shipId)))
          .as("the row lock a retype's update takes")
          .rootCause()
          .isInstanceOfSatisfying(
              SQLException.class,
              refused -> assertThat(refused.getSQLState()).isEqualTo(LOCK_NOT_AVAILABLE));
      return unit;
    });
  }

  @Test
  void theAssignmentNoticeNamesTheTypeAsRenamedAfterTheTransactionLoadedIt() {
    String renamed = TAG + " Cutlass Black";

    afterARenameTheTransactionMissed(renamed, missionId -> addUnit(missionId, null));

    assertThat(
            events.stream(NoticeEvent.class)
                .filter(notice ->
                    notice.eventType() == NotificationEventType.HANGAR_SHIP_ASSIGNED_TO_UNIT))
        .singleElement()
        .satisfies(notice -> assertThat(notice.renderParams()).containsEntry("shipType", renamed));
  }

  /**
   * Runs the unit write after a retype of the ship the transaction missed.
   *
   * @param write the unit write, given the mission's id
   * @param <T> what the write returns
   * @return what the write returned
   */
  private <T> T afterARetypeTheTransactionMissed(@NotNull Function<UUID, T> write) {
    return afterAChangeTheTransactionMissed(
        () ->
            shipRepository
                .findById(shipId)
                .orElseThrow()
                .setShipType(shipTypeRepository.getReferenceById(currentType.getId())),
        loaded ->
            assertThat(loaded.getShipType().getId())
                .as("the persistence context still holds the ship as it loaded it")
                .isEqualTo(formerType.getId()),
        write);
  }

  /**
   * Runs the unit write after a rename of the ship's type the transaction missed.
   *
   * @param name the type's new name
   * @param write the unit write, given the mission's id
   * @param <T> what the write returns
   * @return what the write returned
   */
  private <T> T afterARenameTheTransactionMissed(
      @NotNull String name, @NotNull Function<UUID, T> write) {
    return afterAChangeTheTransactionMissed(
        () -> shipTypeRepository.findById(formerType.getId()).orElseThrow().setName(name),
        loaded ->
            assertThat(loaded.getShipType().getName())
                .as("the persistence context still holds the type as it loaded it")
                .isEqualTo(formerType.getName()),
        write);
  }

  /**
   * Plans a mission the ship's owner joins, loads the ship and its type into the persistence
   * context, changes them in a transaction of its own and then runs the unit write, all in one
   * transaction that rolls back.
   *
   * @param change the change, committed in a transaction of its own
   * @param stillAsLoaded checks that the persistence context still holds the ship as it loaded it
   * @param write the unit write, given the mission's id
   * @param <T> what the write returns
   * @return what the write returned
   */
  private <T> T afterAChangeTheTransactionMissed(
      @NotNull Runnable change,
      @NotNull Consumer<Ship> stillAsLoaded,
      @NotNull Function<UUID, T> write) {
    return new TransactionTemplate(transactionManager)
        .execute(status -> {
          status.setRollbackOnly();
          UUID missionId = plannedMissionWithTheOwner();
          Ship loaded = shipRepository.findById(shipId).orElseThrow();
          Hibernate.initialize(loaded.getShipType());

          inAnotherTransaction(change);

          stillAsLoaded.accept(loaded);
          return write.apply(missionId);
        });
  }

  private UUID plannedMissionWithTheOwner() {
    Mission mission = new Mission();
    mission.setOwningOrgUnit(squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow());
    mission.setName(TAG + " mission");
    mission.setStatus("PLANNED");
    UUID missionId = missionRepository.save(mission).getId();
    missionParticipantService.addParticipant(missionId, owner.getId(), null, null, null);
    return missionId;
  }

  /**
   * Runs work in a transaction of its own and commits it, leaving the test's transaction and its
   * persistence context as they are.
   *
   * @param work the work
   */
  private void inAnotherTransaction(@NotNull Runnable work) {
    TransactionTemplate other = new TransactionTemplate(transactionManager);
    other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    other.executeWithoutResult(_ -> work.run());
  }

  private MissionUnit addUnit(@NotNull UUID missionId, @Nullable UUID shipTypeId) {
    return unitOf(
        missionStructureService.addUnitToMission(
            missionId, "Escort", shipTypeId, shipId, false, null, null, null));
  }

  private static MissionUnit unitOf(@NotNull Mission mission) {
    return mission.getAssignedUnits().stream()
        .filter(unit -> "Escort".equals(unit.getName()))
        .findFirst()
        .orElseThrow();
  }
}
