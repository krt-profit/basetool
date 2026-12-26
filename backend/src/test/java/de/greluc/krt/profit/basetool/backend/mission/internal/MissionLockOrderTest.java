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

import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCommands;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.support.MissionCopies;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each transaction that writes several missions, beside the merge of the account that owns them:
 * both lock the missions by their ids, whatever order the first one finds them in (REQ-SEC-046).
 */
@SpringBootTest
class MissionLockOrderTest {

  private static final String MISSION = "SELECT id FROM mission WHERE id = ? FOR UPDATE";
  private static final String DONE = "done";

  /** Far from every other mission, so that a producer finds the test's alone. */
  private static final Instant NOW = Instant.parse("2090-01-01T12:00:00Z");

  private static final Map<String, Object> IN_A_DAY =
      Map.of("meeting_time", NOW.plus(Duration.ofHours(23).plusMinutes(30)).toString());
  private static final Map<String, Object> IN_AN_HOUR =
      Map.of("meeting_time", NOW.plus(Duration.ofMinutes(30)).toString());

  @Autowired private ApplicationContext context;
  @Autowired private MissionCommands commands;
  @Autowired private MissionReminderNoticeProducer reminders;
  @Autowired private MissionNeverEndedNoticeProducer neverEnded;
  @Autowired private MissionRepository missions;
  @Autowired private UserAccountMergeService merges;
  @Autowired private RoleRepository roles;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private JdbcTemplate jdbc;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final UUID operation = UUID.randomUUID();
  private final UUID lower = UUID.randomUUID();
  private final UUID higher =
      new UUID(lower.getMostSignificantBits(), lower.getLeastSignificantBits() + 1);
  private UUID template;
  private UUID owner;
  private UUID surviving;
  private UUID admin;

  @BeforeEach
  void setUp() {
    HangarFixtures accounts =
        HangarFixtures.of(context).withTag("Order" + UUID.randomUUID()).withCommitted(committed);
    owner = accounts.member("owner").getId();
    surviving = accounts.user("surviving", HangarFixtures.RANKED_OUTSIDE_KEYCLOAK).getId();
    admin =
        accounts
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
    Mission mission = new Mission();
    mission.setName("Order");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    template = committed.mission(missions.save(mission).getId());
    jdbc.update(
        "INSERT INTO operation (id, name, status) VALUES (?, 'Order', 'PLANNED')", operation);
  }

  @AfterEach
  void removeTheOperation() {
    jdbc.update("DELETE FROM operation WHERE id = ?", operation);
  }

  @Test
  void theDeletionOfAnOperationDetachesItsMissions() {
    write(Map.of("operation_id", operation), Map.of("operation_id", operation));

    assertThat(besideTheMerge(() -> commands.detachFromOperation(operation)))
        .containsExactly(DONE, DONE);
    assertThat(filled("operation_id")).isZero();
  }

  @Test
  void theReminderOfADayMarksItsMissions() {
    write(IN_A_DAY, IN_A_DAY);

    assertThat(besideTheMerge(() -> reminders.produce(NOW, 100))).containsExactly(DONE, DONE);
    assertThat(filled("reminder_24h_sent_at")).isEqualTo(2);
  }

  @Test
  void theReminderOfAnHourMarksItsMissions() {
    write(IN_AN_HOUR, IN_AN_HOUR);

    assertThat(besideTheMerge(() -> reminders.produce(NOW, 100))).containsExactly(DONE, DONE);
    assertThat(filled("reminder_1h_sent_at")).isEqualTo(2);
  }

  @Test
  void bothRemindersOfOneRunMarkTheirMissions() {
    write(IN_A_DAY, IN_AN_HOUR);

    assertThat(besideTheMerge(() -> reminders.produce(NOW, 100))).containsExactly(DONE, DONE);
    assertThat(filled("reminder_24h_sent_at")).isEqualTo(1);
    assertThat(filled("reminder_1h_sent_at")).isEqualTo(1);
  }

  @Test
  void theNoticeOfAMissingEndMarksItsMissions() {
    write(
        Map.of("status", "ACTIVE", "planned_end_time", NOW.minus(Duration.ofDays(3)).toString()),
        Map.of("status", "ACTIVE", "planned_end_time", NOW.minus(Duration.ofDays(2)).toString()));

    assertThat(besideTheMerge(() -> neverEnded.produce(NOW, 100))).containsExactly(DONE, DONE);
    assertThat(filled("never_ended_notified_at")).isEqualTo(2);
  }

  /** Commits the member's missions, the one with the higher id first. */
  private void write(
      @NotNull Map<String, Object> ofTheHigher, @NotNull Map<String, Object> ofTheLower) {
    MissionCopies copies = new MissionCopies(context, committed);
    copies.copy(template, higher, owned(ofTheHigher));
    copies.copy(template, lower, owned(ofTheLower));
  }

  @NotNull
  private Map<String, Object> owned(@NotNull Map<String, Object> columns) {
    Map<String, Object> all = new HashMap<>(columns);
    all.put("owner_id", owner);
    return all;
  }

  /** Lets the write wait for the mission with the higher id before the merge starts. */
  @NotNull
  private List<String> besideTheMerge(@NotNull Runnable write) {
    Callable<String> writing =
        () ->
            new TransactionTemplate(transactions)
                .execute(_ -> {
                  write.run();
                  return DONE;
                });
    Callable<String> merging =
        () -> {
          merges.merge(owner, surviving, admin);
          return DONE;
        };
    return new HeldRows(context).holding(List.of(writing, merging), MISSION, higher);
  }

  private int filled(@NotNull String column) {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(" + column + ") FROM mission WHERE id IN (?, ?)",
            Integer.class,
            higher,
            lower);
    return count == null ? 0 : count;
  }
}
