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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The daily loaner repair run against Postgres (REQ-HANGAR-036): it brings a drifted member's
 * loaners back in line in both directions as the system, audits and counts the repair and releases
 * a removed loaner's mission unit with the gap notice, and leaves a member whose loaners match
 * untouched.
 *
 * <p>Runs in a rolled-back transaction, which the run's own transactions join, so the notices are
 * asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoanerRepairRunIntegrationTest {

  private static final String TAG = "Repair" + UUID.randomUUID().toString().substring(0, 8);

  /** One row of a concept ship granting two loaners. */
  private static final String[][] MATRIX = {{"Kraken", "Polaris, Mole"}};

  @Autowired private LoanerRepairRun repairRun;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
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

  private ShipType kraken;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    // Loaner rows other test classes committed would be repaired too and skew the counts.
    jdbc.update("DELETE FROM ship WHERE origin = 'LOANER'");
    kraken = shipType("Kraken", false);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    arrow = shipType("Arrow", true);
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    matrix.keep(MATRIX);
    matrix.mapShip("Kraken", kraken);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
  }

  @Test
  void aDriftedMemberIsRepairedInBothDirectionsAsTheSystem_andTheRepairIsCounted() {
    User ada = user("ada");
    ship(ada, kraken);
    UUID stray = insertLoaner(ada, arrow);
    unit(mission("PLANNED"), stray, arrow);
    events.clear();
    Map<String, Double> before = counts();

    AtomicInteger checked = new AtomicInteger();
    LoanerChangeCounts.countedAtCommit(() -> checked.set(repairRun.repairAll()));

    assertThat(checked.get()).isEqualTo(1);
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(reconciled(ada))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("details"))
              .isEqualTo(
                  "trigger=REPAIR added="
                      + sorted(polaris.getId(), mole.getId())
                      + " removed="
                      + arrow.getId()
                      + " detachedUnits=1");
          assertThat(row.get("actor_handle")).isEqualTo("system");
          assertThat(row.get("actor_user_id")).isNull();
        });
    Map<String, Double> after = counts();
    assertThat(after.get("repairs added") - before.get("repairs added")).isEqualTo(2.0);
    assertThat(after.get("repairs removed") - before.get("repairs removed")).isEqualTo(1.0);
    assertThat(after.get("changes added") - before.get("changes added")).isEqualTo(2.0);
    assertThat(after.get("changes removed") - before.get("changes removed")).isEqualTo(1.0);
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("causeCode", "LOANER_ENDED")
                .containsEntry("shipType", arrow.getName()));
    assertThat(notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE))
        .as("a repair is no catalogue trigger")
        .isEmpty();
  }

  @Test
  void aMemberWhoseLoanersMatchTheirShipsIsLeftUntouched() {
    User bob = user("bob");
    ship(bob, kraken);
    repairRun.repairAll();
    List<UUID> loaners = loanerIds(bob);
    events.clear();
    Map<String, Double> before = counts();

    int checked = repairRun.repairAll();

    assertThat(checked).isEqualTo(1);
    assertThat(loanerIds(bob)).containsExactlyInAnyOrderElementsOf(loaners).hasSize(2);
    assertThat(reconciled(bob)).as("only the first repair").hasSize(1);
    assertThat(counts()).isEqualTo(before);
    assertThat(events.stream(NoticeEvent.class)).isEmpty();
  }

  @Test
  void aRepairThatAddsALoanerOfAPossibleFormerLoanersTypeTellsTheMemberNothing() {
    User carol = user("carol");
    ship(carol, kraken);
    Ship imported = ship(carol, polaris);
    imported.setOriginLocked(true);
    shipRepository.saveAndFlush(imported);
    events.clear();

    repairRun.repairAll();

    assertThat(loanerTypes(carol)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(notices(NotificationEventType.HANGAR_POSSIBLE_FORMER_LOANERS)).isEmpty();
  }

  private List<UUID> loanerTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        member.getId());
  }

  private List<UUID> loanerIds(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT id FROM ship WHERE owner_id = ? AND origin = 'LOANER'", UUID.class, member.getId());
  }

  private List<Map<String, Object>> reconciled(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details, actor_handle, actor_user_id FROM audit_event"
            + " WHERE event_type = 'HANGAR_LOANERS_RECONCILED' AND target_user_id = ?"
            + " ORDER BY occurred_at",
        member.getId());
  }

  /**
   * Reads the repair counters and the repair trigger's change counters.
   *
   * @return each count by {@code repairs} or {@code changes} and the change label
   */
  private Map<String, Double> counts() {
    return Stream.of(HangarMetricNames.LOANER_CHANGE_ADDED, HangarMetricNames.LOANER_CHANGE_REMOVED)
        .flatMap(change ->
            Stream.of(
                Map.entry(
                    "repairs " + change,
                    meterRegistry
                        .get(HangarMetricNames.LOANER_REPAIRS)
                        .tag(HangarMetricNames.TAG_CHANGE, change)
                        .counter()
                        .count()),
                Map.entry(
                    "changes " + change,
                    meterRegistry
                        .get(HangarMetricNames.LOANER_CHANGES)
                        .tag(HangarMetricNames.TAG_TRIGGER, "repair")
                        .tag(HangarMetricNames.TAG_CHANGE, change)
                        .counter()
                        .count())))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private static String sorted(@NotNull UUID... ids) {
    return Stream.of(ids).map(UUID::toString).sorted().collect(Collectors.joining(","));
  }

  private UUID insertLoaner(@NotNull User member, @NotNull ShipType type) {
    UUID id = UUID.randomUUID();
    loanerRows.insertLoaner(id, member.getId(), type.getId(), null, null, "{}", Instant.now());
    return id;
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-" + name + "-" + UUID.randomUUID());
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

  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  private void unit(@NotNull Mission mission, @NotNull UUID shipId, @NotNull ShipType type) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(TAG + " unit");
    unit.setShipType(entityManager.getReference(ShipType.class, type.getId()));
    unit.setShip(entityManager.getReference(Ship.class, shipId));
    missionUnitRepository.save(unit);
    entityManager.flush();
    entityManager.clear();
  }
}
