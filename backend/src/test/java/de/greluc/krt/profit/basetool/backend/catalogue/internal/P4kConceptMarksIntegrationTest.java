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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * A P4K write of ship-type GUIDs is a catalogue trigger (REQ-P4K-081, REQ-HANGAR-036): a GUID
 * arriving on a type the applied loaner matrix marks makes it flight ready, recorded with the cause
 * {@code P4K}; its holders' loaners end and they are told once, and a GUID leaving makes the type a
 * concept ship again. An APPLY only notes the marks its GUIDs moved, for its settlement.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class P4kConceptMarksIntegrationTest {

  private static final String TAG = "P4kMarks" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private ApplicationContext context;
  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private ShipType hullD;
  private ShipType hullC;
  private User ada;

  @BeforeEach
  void setUp() {
    hullD = shipType("Hull D", false);
    hullC = shipType("Hull C", true);
    ada = user();
    ship(ada, hullD);
    LoanerMatrixFixture matrix = LoanerMatrixFixture.reset(context);
    matrix.keep(new String[][] {{"Hull D", "Hull C"}});
    matrix.mapShip("Hull D", hullD);
    matrix.mapLoaner("Hull C", hullC);
    events.clear();
  }

  @Test
  void aGuidArrivingOnAMarkedTypeEndsItsLoaners_withTheCauseP4k() {
    assertThat(loaners()).containsExactly(hullC.getId());
    P4kConceptMarks.GuidHolders before = conceptMarks.before();

    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
    LoanerGrantOutcome outcome = conceptMarks.settle(before);

    assertThat(outcome).isEqualTo(new LoanerGrantOutcome(1, 0, 1, 0));
    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(loaners()).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event"
                    + " WHERE event_type = 'CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED'"
                    + " AND subject_id = ? ORDER BY occurred_at DESC LIMIT 1",
                String.class,
                hullD.getId()))
        .startsWith("cause=P4K from=CONCEPT_SHIP to=FLIGHT_READY");
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
                    + " AND target_user_id = ? ORDER BY occurred_at DESC LIMIT 1",
                String.class,
                ada.getId()))
        .startsWith("trigger=CONCEPT_MARK ");
    assertThat(notices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("markCode", "FLIGHT_READY_LOANERS_REMOVED")
              .containsEntry("flightReady", hullD.getName())
              .containsEntry("loanersRemoved", hullC.getName());
        });
  }

  @Test
  void aGuidLeavingAMarkedTypeMakesItAConceptShipAgain_andItsLoanerReturns() {
    P4kConceptMarks.GuidHolders arrival = conceptMarks.before();
    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
    conceptMarks.settle(arrival);
    assertThat(loaners()).isEmpty();
    P4kConceptMarks.GuidHolders leaving = conceptMarks.before();
    events.clear();

    jdbc.update("UPDATE ship_type SET p4k_uuid = NULL WHERE id = ?", hullD.getId());
    LoanerGrantOutcome outcome = conceptMarks.settle(leaving);

    assertThat(outcome).isEqualTo(new LoanerGrantOutcome(1, 1, 0, 0));
    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(loaners()).containsExactly(hullC.getId());
    assertThat(notices())
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("markCode", "CONCEPT_SHIP_LOANERS_ADDED")
                .containsEntry("loanersAdded", hullC.getName()));
  }

  @Test
  void anApplyNotesOnlyTheTypesWhoseMarkItsGuidsMoved_andChangesNoLoanerItself() {
    P4kConceptMarks.GuidHolders before = conceptMarks.holders();
    ShipType created = shipType("Hull Z", true);
    UUID run = UUID.randomUUID();

    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
    int noted = conceptMarks.notePending(before, run, Instant.now());

    assertThat(noted).isEqualTo(1);
    assertThat(pending())
        .containsEntry(hullD.getId(), false)
        .doesNotContainKey(created.getId())
        .doesNotContainKey(hullC.getId());
    assertThat(loaners()).as("the APPLY reconciles nothing").containsExactly(hullC.getId());
    assertThat(notices()).isEmpty();
  }

  @Test
  void aPendingMarkKeepsTheStateBeforeTheEarliestUnsettledApply_soTwoFlipsSettleToNothing() {
    P4kConceptMarks.GuidHolders arrival = conceptMarks.holders();
    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
    conceptMarks.notePending(arrival, UUID.randomUUID(), Instant.now());
    P4kConceptMarks.GuidHolders leaving = conceptMarks.holders();
    jdbc.update("UPDATE ship_type SET p4k_uuid = NULL WHERE id = ?", hullD.getId());

    assertThat(conceptMarks.notePending(leaving, UUID.randomUUID(), Instant.now())).isZero();
    shipTypeRepository.lockLoanerGrants();
    P4kConceptMarks.Settled settled = conceptMarks.settlePending();

    assertThat(settled.marks()).isZero();
    assertThat(pending()).doesNotContainKey(hullD.getId());
    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(loaners()).containsExactly(hullC.getId());
  }

  @Test
  void aWriteThatMovesNoGuidChangesNothing() {
    LoanerGrantOutcome outcome = conceptMarks.settle(conceptMarks.before());

    assertThat(outcome).isEqualTo(LoanerGrantOutcome.NONE);
    assertThat(loaners()).containsExactly(hullC.getId());
    assertThat(notices()).isEmpty();
  }

  private ShipTypeStatus status(@NotNull ShipType type) {
    entityManager.flush();
    entityManager.clear();
    return ConceptShips.typeStatus(shipTypeRepository.findById(type.getId()).orElseThrow());
  }

  private List<UUID> loaners() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        ada.getId());
  }

  private Map<UUID, Boolean> pending() {
    entityManager.flush();
    Map<UUID, Boolean> pending = new HashMap<>();
    jdbc.query(
        "SELECT ship_type_id, held_p4k_guid FROM p4k_concept_mark_pending",
        row -> {
          pending.put(row.getObject(1, UUID.class), row.getBoolean(2));
        });
    return pending;
  }

  private List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(event -> event.eventType() == NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE)
        .toList();
  }

  private User user() {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-ada-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  private void ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    shipRepository.saveAndFlush(ship);
  }
}
