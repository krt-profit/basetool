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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerChangeCounts;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LostLoadouts;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.MeterRegistry;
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
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaners through a ship-type merge against Postgres (REQ-HANGAR-041, REQ-DATA-042): a loaner
 * of the merged type moves onto the survivor with its state and assignment, a member already
 * holding a loaner of the survivor keeps that one while the carried one goes with the gap notice if
 * it was assigned, the hide marks follow by the same rule (REQ-HANGAR-044), the survivor takes the
 * merged type's matrix mark, and the reconciler runs afterwards.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class ShipTypeMergeLoanersIntegrationTest {

  private static final String TAG = "TypeMerge" + UUID.randomUUID().toString().substring(0, 8);

  /** The advisory-lock space of the loaner-grants lock. */
  private static final int LOANER_GRANTS = ShipTypeRepository.LOANER_GRANTS_LOCK_SPACE;

  @Autowired private ApplicationContext context;
  @Autowired private ShipTypeMergeService merges;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionUnitRepository missionUnitRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private LoanerMatrixFixture matrix;
  private HangarFixtures seed;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType polaris;
  private ShipType polarisGs;

  @BeforeEach
  void setUp() {
    matrix = LoanerMatrixFixture.reset(context);
    seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    hullD = seed.shipType("Hull D", false);
    polaris = seed.shipType("Polaris", true);
    polarisGs = seed.shipType("Polaris GS", true);
  }

  @Test
  void aMemberHoldingLoanersOfBothTypesKeepsTheSurvivors_andTheCarriedOneGoesWithTheGapNotice() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, hullD);
    User dave = seed.user("dave");
    seed.ship(dave, kraken);
    seed.ship(dave, hullD);
    applyMatrix();
    UUID adasSurvivorLoaner = loanerId(ada, polarisGs);
    UUID unit = unit(mission("PLANNED"), loanerId(ada, polaris), polaris);
    UUID davesSurvivorLoaner = loanerId(dave, polarisGs);
    double removedBefore = changes("ship_type_merge", "removed");
    events.clear();

    LoanerChangeCounts.countedAtCommit(this::mergePolaris);

    assertThat(loanerIds(ada)).containsExactly(adasSurvivorLoaner);
    assertThat(loanerIds(dave)).containsExactly(davesSurvivorLoaner);
    assertThat(
            jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit))
        .as("the dropped loaner's unit keeps only its type")
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT ship_type_id FROM mission_unit WHERE id = ?", UUID.class, unit))
        .isEqualTo(polarisGs.getId());
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(
            notice -> assertThat(notice.renderParams()).containsEntry("causeCode", "LOANER_ENDED"));
    assertThat(reconciled(ada))
        .last()
        .isEqualTo(
            "trigger=SHIP_TYPE_MERGE added= removed=" + polaris.getId() + " detachedUnits=1");
    assertThat(reconciled(dave))
        .last()
        .isEqualTo(
            "trigger=SHIP_TYPE_MERGE added= removed=" + polaris.getId() + " detachedUnits=0");
    assertThat(changes("ship_type_merge", "removed") - removedBefore).isEqualTo(2.0);
  }

  @Test
  void aMergedType_leavesTheLoadoutsOfItsShips_andADroppedDuplicateTakesItsOwnAlong() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, hullD);
    applyMatrix();
    UUID dropped = loanerId(ada, polaris);
    UUID ship = seed.ship(seed.user("bob"), polaris).getId();
    activeLoadout(dropped);
    UUID kept = activeLoadout(ship);

    LostLoadouts.announcedAtCommit(this::mergePolaris);
    entityManager.flush();

    assertThat(
            jdbc.queryForObject(
                "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship))
        .isEqualTo(kept);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM ship_loadout WHERE ship_id = ?", Integer.class, dropped))
        .isZero();
    assertThat(reconciled(ada)).last().asString().endsWith(" loadouts=1 activeMarks=1 shares=0");
    assertThat(LostLoadouts.told(events))
        .containsExactly(LostLoadouts.notice(ada.getId(), polaris.getName(), 1));
  }

  private UUID activeLoadout(UUID ship) {
    UUID loadout = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, 1, 'Escort')",
        loadout,
        ship);
    jdbc.update(
        "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at) VALUES (?, ?, now())",
        ship,
        loadout);
    return loadout;
  }

  @Test
  void theMergeTakesTheLoanerGrantsLockExclusivelyBeforeItMovesAShip() {
    seed.ship(seed.user("frank"), polaris);
    assertThat(advisoryLockModes()).as("nothing took it before the merge").isEmpty();

    mergePolaris();

    assertThat(advisoryLockModes()).containsExactly("ExclusiveLock");
  }

  @Test
  void aLoanerOnlyTheMergedTypeGrantedMovesOntoTheSurvivorWithItsStateAndAssignment() {
    User bob = seed.user("bob");
    seed.ship(bob, kraken);
    User erin = seed.user("erin");
    seed.ship(erin, kraken);
    applyMatrix();
    UUID bobsLoaner = loanerId(bob, polaris);
    jdbc.update("UPDATE ship SET fitted = TRUE WHERE id = ?", bobsLoaner);
    UUID unit = unit(mission("PLANNED"), bobsLoaner, polaris);
    UUID erinsLoaner = loanerId(erin, polaris);
    events.clear();

    mergePolaris();

    assertThat(loanerIds(bob)).containsExactly(bobsLoaner);
    assertThat(loanerIds(erin)).containsExactly(erinsLoaner);
    assertThat(
            jdbc.queryForObject(
                "SELECT ship_type_id FROM ship WHERE id = ?", UUID.class, bobsLoaner))
        .isEqualTo(polarisGs.getId());
    assertThat(
            jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, bobsLoaner))
        .isTrue();
    assertThat(
            jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit))
        .as("the carried loaner stays assigned")
        .isEqualTo(bobsLoaner);
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event"
                    + " WHERE event_type = 'HANGAR_SHIP_CATALOGUE_REASSIGNED' AND subject_id = ?",
                String.class,
                bobsLoaner))
        .isEqualTo(
            "retiredShipType="
                + polaris.getId()
                + " survivorShipType="
                + polarisGs.getId()
                + " loaner=true");
    assertThat(reconciled(bob)).as("the reconcile afterwards finds nothing to change").isEmpty();
  }

  @Test
  void aMergedGrantingTypeGivesItsMatrixMarkToTheSurvivor_whoseShipsGainTheirLoaners() {
    ShipType krakenTwin = seed.shipType("Kraken Privateer", false);
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    User carol = seed.user("carol");
    seed.ship(carol, krakenTwin);
    applyMatrix();
    UUID adasLoaner = loanerId(ada, polaris);
    assertThat(loanerIds(carol)).isEmpty();
    int announcedBefore = loanerAnnouncements(adasLoaner);

    assertThat(
            merges.merge(
                kraken.getId(),
                krakenTwin.getId(),
                null,
                ShipTypeMergeReason.NAME_WITHOUT_MANUFACTURER_IS_P4K_NAME))
        .isTrue();

    assertThat(status(krakenTwin)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(loanerIds(ada))
        .as("the merged type's loaner is kept, not issued anew")
        .containsExactly(adasLoaner);
    assertThat(
            jdbc.queryForObject(
                "SELECT CAST(loaner_granting_types AS text) FROM ship WHERE id = ?",
                String.class,
                adasLoaner))
        .as("the kept loaner's granting type is the survivor")
        .isEqualTo("{" + krakenTwin.getId() + "}");
    assertThat(loanerAnnouncements(adasLoaner))
        .as("the new granting type brings the loaner into the loaner feed")
        .isGreaterThan(announcedBefore);
    assertThat(loanerIds(carol)).hasSize(1);
    assertThat(reconciled(carol))
        .singleElement()
        .isEqualTo(
            "trigger=SHIP_TYPE_MERGE added=" + polaris.getId() + " removed= detachedUnits=0");
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event"
                    + " WHERE event_type = 'CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED'"
                    + " AND subject_id = ?",
                String.class,
                krakenTwin.getId()))
        .startsWith("cause=MATRIX from=NOT_IN_GAME to=CONCEPT_SHIP");
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_SHIP_TYPE_MERGED'"
                    + " AND subject_id = ?",
                String.class,
                krakenTwin.getId()))
        .endsWith("members=1 loanersAdded=1 loanersRemoved=0");
  }

  @Test
  void theHideMarksMoveOntoTheSurvivorByTheRuleOfTheLoaners() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, hullD);
    User bob = seed.user("bob");
    seed.ship(bob, kraken);
    User erin = seed.user("erin");
    seed.ship(erin, kraken);
    User frank = seed.user("frank");
    applyMatrix();
    hide(ada, polaris);
    hide(bob, polarisGs);
    hide(erin, polaris);
    hide(frank, polaris);

    mergePolaris();

    assertThat(hiddenTypes(ada)).as("the survivor's loaner keeps its state").isEmpty();
    assertThat(hiddenTypes(bob)).as("the carried loaner keeps its state").isEmpty();
    assertThat(hiddenTypes(erin)).containsExactly(polarisGs.getId());
    assertThat(hiddenTypes(frank))
        .as("a member holding neither keeps the mark")
        .containsExactly(polarisGs.getId());
  }

  /** Keeps a revision of two concept rows and resolves every text of it, so it applies. */
  private void applyMatrix() {
    matrix.apply(
        new String[][] {{"Kraken", "Polaris"}, {"Hull D", "Polaris GS"}},
        Map.of(
            "Kraken", List.of(kraken),
            "Hull D", List.of(hullD),
            "Polaris", List.of(polaris),
            "Polaris GS", List.of(polarisGs)));
  }

  /** Merges the Polaris into the row of its {@code _GS} record, as a P4K import does. */
  private void mergePolaris() {
    assertThat(
            merges.merge(
                polaris.getId(),
                polarisGs.getId(),
                polarisGs.getP4kUuid(),
                ShipTypeMergeReason.SUPERSEDED_BY_GS_RECORD))
        .isTrue();
  }

  private ShipTypeStatus status(@NotNull ShipType type) {
    entityManager.flush();
    entityManager.clear();
    return ConceptShips.typeStatus(shipTypeRepository.findById(type.getId()).orElseThrow());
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

  private int loanerAnnouncements(@NotNull UUID loaner) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM exchange_change WHERE resource = 'LOANER' AND entity_key = ?",
            Integer.class,
            loaner.toString()));
  }

  private List<String> reconciled(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
            + " AND target_user_id = ? AND details LIKE 'trigger=SHIP_TYPE_MERGE%'"
            + " ORDER BY occurred_at",
        String.class, member.getId());
  }

  private List<String> advisoryLockModes() {
    return jdbc.queryForList(
        "SELECT mode FROM pg_locks WHERE locktype = 'advisory' AND classid = ?::oid"
            + " AND objid = 0 AND objsubid = 2 AND pid = pg_backend_pid()",
        String.class,
        LOANER_GRANTS);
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

  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  private UUID unit(@NotNull Mission mission, @NotNull UUID shipId, @NotNull ShipType type) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(TAG + " unit");
    unit.setShipType(entityManager.getReference(ShipType.class, type.getId()));
    unit.setShip(entityManager.getReference(Ship.class, shipId));
    UUID id = missionUnitRepository.save(unit).getId();
    entityManager.flush();
    entityManager.clear();
    return id;
  }
}
