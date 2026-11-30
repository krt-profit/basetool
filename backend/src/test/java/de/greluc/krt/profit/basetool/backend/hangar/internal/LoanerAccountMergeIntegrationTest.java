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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaners through the account merge against Postgres (REQ-HANGAR-041, REQ-SEC-046): a loaner
 * only the source held moves with its state and assignment, the target's own loaner of a type both
 * held stays while the source's goes with the gap notice if it was assigned, which a unit the
 * source was responsible for addresses to the target, the target is reconciled afterwards, the
 * merge's audit row counts the loaners moved and dropped, and the hide marks follow the loaners by
 * the same rule (REQ-HANGAR-044).
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoanerAccountMergeIntegrationTest {

  private static final String TAG = "AcctMerge" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private ApplicationContext context;
  @Autowired private UserAccountMergeService mergeService;
  @Autowired private LoanerRowRepository loanerRows;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionUnitRepository missionUnitRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  @MockitoBean private KeycloakService keycloakService;

  private LoanerMatrixFixture matrix;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;
  private User source;
  private User target;
  private User admin;

  @BeforeEach
  void setUp() {
    matrix = LoanerMatrixFixture.reset(context);
    kraken = shipType("Kraken", false);
    hullD = shipType("Hull D", false);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    arrow = shipType("Arrow", true);
    source = user("source");
    target = user("target");
    admin = user("admin");
  }

  @Test
  void theSourcesLoanersFollow_theTargetsOwnStays_andTheTargetIsReconciledAfterwards() {
    ship(source, kraken);
    ship(target, hullD);
    applyMatrix();
    UUID targetsPolaris = loanerId(target, polaris);
    UUID sourcesPolaris = loanerId(source, polaris);
    UUID sourcesMole = loanerId(source, mole);
    jdbc.update("UPDATE ship SET fitted = TRUE WHERE id = ?", sourcesMole);
    Mission planned = mission("PLANNED");
    UUID droppedUnit = unit(planned, sourcesPolaris, polaris);
    UUID movedUnit = unit(planned, sourcesMole, mole);
    loanerRows.insertLoaner(
        UUID.randomUUID(), target.getId(), arrow.getId(), null, null, "{}", Instant.now());
    double removedBefore = changes("account_merge", "removed");
    events.clear();

    LoanerChangeCounts.countedAtCommit(this::merge);

    assertThat(loanerIds(target)).containsExactlyInAnyOrder(targetsPolaris, sourcesMole);
    assertThat(shipCount(source)).as("the source keeps no ship and no loaner").isZero();
    assertThat(
            jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, sourcesMole))
        .isTrue();
    assertThat(unitShip(movedUnit)).as("the moved loaner stays assigned").isEqualTo(sourcesMole);
    assertThat(unitShip(droppedUnit)).as("the dropped loaner's unit keeps only its type").isNull();
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("causeCode", "LOANER_ENDED")
                .containsEntry("shipType", polaris.getName()));
    assertThat(reconciled(source))
        .containsExactly(
            "trigger=ACCOUNT_MERGE added= removed=" + polaris.getId() + " detachedUnits=1");
    assertThat(reconciled(target))
        .as("the reconcile afterwards ends the loaner nothing grants")
        .containsExactly(
            "trigger=ACCOUNT_MERGE added= removed=" + arrow.getId() + " detachedUnits=0");
    assertThat(userMerged())
        .contains(" ship.owner_id=1 ship.owner_id.loaners=1 ship.owner_id.loaners.dropped=1");
    assertThat(changes("account_merge", "removed") - removedBefore).isEqualTo(2.0);
  }

  @Test
  void theDroppedLoanersGapNoticeGoesToTheTarget_whereTheSourceWasTheUnitsResponsible() {
    User other = user("other");
    ship(source, kraken);
    ship(target, hullD);
    applyMatrix();
    UUID sourcesPolaris = loanerId(source, polaris);
    unit(mission("PLANNED"), sourcesPolaris, polaris, source);
    unit(mission("ACTIVE"), sourcesPolaris, polaris, other);
    events.clear();

    merge();

    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .extracting(NoticeEvent::contextRecipientUserId)
        .as("the source's unit is the target's after the merge; another member's stays theirs")
        .containsExactlyInAnyOrder(target.getId(), other.getId());
  }

  @Test
  void anUnassignedDuplicateGoesWithoutANotice_andAnUnassignedLoanerMovesAsItIs() {
    ship(source, kraken);
    ship(target, hullD);
    applyMatrix();
    UUID targetsPolaris = loanerId(target, polaris);
    UUID sourcesMole = loanerId(source, mole);
    events.clear();

    LoanerChangeCounts.countedAtCommit(this::merge);

    assertThat(loanerIds(target)).containsExactlyInAnyOrder(targetsPolaris, sourcesMole);
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION)).isEmpty();
    assertThat(reconciled(source))
        .containsExactly(
            "trigger=ACCOUNT_MERGE added= removed=" + polaris.getId() + " detachedUnits=0");
    assertThat(reconciled(target)).as("the target's loaners already match its ships").isEmpty();
    assertThat(userMerged())
        .contains(" ship.owner_id=1 ship.owner_id.loaners=1 ship.owner_id.loaners.dropped=1");
  }

  @Test
  void theLoanerFeedEndsTheSourcesLoaners_andAnnouncesTheMovedOneAndTheRegrantedOneToTheTarget() {
    ship(source, kraken);
    ship(target, hullD);
    applyMatrix();
    UUID targetsPolaris = loanerId(target, polaris);
    UUID sourcesPolaris = loanerId(source, polaris);
    UUID sourcesMole = loanerId(source, mole);
    int sourceBefore = loanerFeed(source).size();
    int targetBefore = loanerFeed(target).size();

    merge();

    assertThat(loanerFeed(source).subList(sourceBefore, loanerFeed(source).size()))
        .as("the dropped and the moved loaner leave the source's feed")
        .contains(sourcesPolaris.toString(), sourcesMole.toString());
    assertThat(loanerFeed(target).subList(targetBefore, loanerFeed(target).size()))
        .as("the moved loaner arrives, the kept one now granted by the Kraken too")
        .contains(sourcesMole.toString(), targetsPolaris.toString())
        .doesNotContain(sourcesPolaris.toString());
    assertThat(
            jdbc.queryForObject(
                "SELECT CAST(loaner_granting_types AS text) FROM ship WHERE id = ?",
                String.class,
                targetsPolaris))
        .contains(kraken.getId().toString(), hullD.getId().toString());
  }

  private List<String> loanerFeed(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT entity_key FROM exchange_change WHERE user_id = ? AND resource = 'LOANER'"
            + " ORDER BY seq",
        String.class,
        member.getId());
  }

  @Test
  void aSourceWithoutLoanersReportsItsShipsAlone_afterTheMergeTookBothAccountsLoanerLocks() {
    ship(source, kraken);
    ship(source, hullD);
    entityManager.flush();
    assertThat(advisoryLocks(ShipTypeRepository.LOANER_GRANTS_LOCK_SPACE, 0)).isEmpty();

    merge();

    assertThat(advisoryLocks(ShipTypeRepository.LOANER_GRANTS_LOCK_SPACE, 0))
        .containsExactly("ShareLock");
    assertThat(memberLock(source)).containsExactly("ExclusiveLock");
    assertThat(memberLock(target)).containsExactly("ExclusiveLock");
    assertThat(userMerged()).contains(" ship.owner_id=2").doesNotContain("loaners");
  }

  @Test
  void theHideMarksFollowTheLoaners_andTheMarksOfTypesNeitherHoldsAreUnited() {
    ShipType buccaneer = shipType("Buccaneer", true);
    ship(source, kraken);
    ship(target, hullD);
    matrix.keep(new String[][] {{"Kraken", "Polaris, Mole, Buccaneer"}, {"Hull D", "Polaris"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull D", hullD);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Buccaneer", buccaneer);
    hide(source, polaris);
    hide(source, buccaneer);
    hide(source, arrow);
    hide(target, mole);

    merge();

    assertThat(hiddenTypes(target))
        .as("the target's shown Polaris stays shown, the source's shown Mole moves shown")
        .containsExactlyInAnyOrder(buccaneer.getId(), arrow.getId());
    assertThat(hiddenTypes(source)).isEmpty();
    assertThat(userMerged()).contains(" hangar_loaner_hidden.owner_id=2");
  }

  /** Keeps a revision of two concept rows and resolves every text of it, so it applies. */
  private void applyMatrix() {
    matrix.keep(new String[][] {{"Kraken", "Polaris, Mole"}, {"Hull D", "Polaris"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull D", hullD);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
  }

  private void merge() {
    entityManager.flush();
    mergeService.merge(source.getId(), target.getId(), admin.getId());
    entityManager.flush();
  }

  private List<UUID> loanerIds(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT id FROM ship WHERE owner_id = ? AND origin = 'LOANER'", UUID.class, member.getId());
  }

  private UUID loanerId(@NotNull User member, @NotNull ShipType type) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin = 'LOANER'",
            UUID.class,
            member.getId(),
            type.getId()));
  }

  private void hide(@NotNull User member, @NotNull ShipType type) {
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?, now())",
        member.getId(),
        type.getId());
  }

  private List<UUID> hiddenTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM hangar_loaner_hidden WHERE owner_id = ?",
        UUID.class,
        member.getId());
  }

  private long shipCount(@NotNull User member) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM ship WHERE owner_id = ?", Long.class, member.getId()));
  }

  private UUID unitShip(@NotNull UUID unit) {
    return jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  private List<String> reconciled(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
            + " AND target_user_id = ? AND details LIKE 'trigger=ACCOUNT_MERGE%'"
            + " ORDER BY occurred_at",
        String.class, member.getId());
  }

  private String userMerged() {
    return jdbc.queryForObject(
        "SELECT details FROM audit_event WHERE event_type = 'USER_MERGED' AND target_user_id = ?",
        String.class,
        target.getId());
  }

  private List<String> memberLock(@NotNull User member) {
    return advisoryLocks(LoanerRowRepository.MEMBER_LOANERS_LOCK_SPACE, member.getId().hashCode());
  }

  private List<String> advisoryLocks(int space, int key) {
    return jdbc.queryForList(
        "SELECT mode FROM pg_locks WHERE locktype = 'advisory' AND classid = ?::oid"
            + " AND objid = ?::oid AND objsubid = 2 AND pid = pg_backend_pid()",
        String.class,
        Integer.toUnsignedLong(space),
        Integer.toUnsignedLong(key));
  }

  private double changes(@NotNull String trigger, @NotNull String change) {
    return meterRegistry
        .get(HangarMetricNames.LOANER_CHANGES)
        .tag(HangarMetricNames.TAG_TRIGGER, trigger)
        .tag(HangarMetricNames.TAG_CHANGE, change)
        .counter()
        .count();
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-" + name + "-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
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

  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  private UUID unit(@NotNull Mission mission, @NotNull UUID shipId, @NotNull ShipType type) {
    return unit(mission, shipId, type, null);
  }

  private UUID unit(
      @NotNull Mission mission,
      @NotNull UUID shipId,
      @NotNull ShipType type,
      @Nullable User responsible) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(entityManager.getReference(Mission.class, mission.getId()));
    unit.setName(TAG + " unit " + UUID.randomUUID());
    unit.setShipType(entityManager.getReference(ShipType.class, type.getId()));
    unit.setShip(entityManager.getReference(Ship.class, shipId));
    if (responsible != null) {
      unit.setResponsibleUser(entityManager.getReference(User.class, responsible.getId()));
    }
    UUID id = missionUnitRepository.save(unit).getId();
    entityManager.flush();
    entityManager.clear();
    return id;
  }
}
