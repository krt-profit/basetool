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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A loadout a member writes after an import judged the loadouts and before the import commits is
 * announced once the import has committed (REQ-LXCH-003).
 */
@SpringBootTest
@RecordApplicationEvents
class LoadoutImportWindowTest {

  @Autowired private LoadoutImportObserver importObserver;
  @Autowired private LoadoutCommands commands;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private LoadoutStatusRechecks rechecks;
  @Autowired private LoadoutStatusRecheckRepository waiting;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private EquipmentFixtures parts;
  private User member;
  private UUID ship;
  private UUID loadout;

  @AfterEach
  void removeNotes() {
    jdbc.update("DELETE FROM loadout_status_recheck");
  }

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context)
            .withTag("ImportWindow" + UUID.randomUUID())
            .withCommitted(committed);
    parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type).getId();
    loadout = create("Escort");
    clearInvocations(publisher);
  }

  @Test
  void aLoadoutSavedInTheWindow_isNamedAfterTheCommit_andItsOwnersPagesRefresh() {
    create("Untouched");
    clearInvocations(publisher);

    anImport(_ -> {
      saveShield();
      assertThat(named()).isEmpty();
    });

    assertThat(named()).containsExactly(loadout);
    verify(publisher).publishAfterCommit(eq(room()), any());
  }

  @Test
  void aLoadoutCreatedInTheWindow_isNamedAfterTheCommit() {
    AtomicReference<UUID> created = new AtomicReference<>();

    anImport(_ -> created.set(create("Second")));

    assertThat(named()).containsExactly(created.get());
  }

  @Test
  void anImportWithoutAWriteInTheWindow_namesNothing() {
    anImport(_ -> {});

    assertThat(named()).isEmpty();
    verify(publisher, never()).publishAfterCommit(eq(room()), any());
  }

  @Test
  void aRolledBackImport_namesNothing() {
    anImport(status -> {
      saveShield();
      status.setRollbackOnly();
    });

    assertThat(named()).isEmpty();
  }

  @Test
  void aFailedAnnouncement_leavesTheImportCommitted() {
    doThrow(new IllegalStateException("no announcement"))
        .when(publisher)
        .publishAfterCommit(eq(room()), any());

    anImport(_ -> {
      saveShield();
      parts.retire(parts.gun);
    });

    assertThat(named()).as("the announcement was tried").containsExactly(loadout);
    assertThat(
            jdbc.queryForObject(
                "SELECT p4k_hidden_at IS NOT NULL FROM game_item WHERE id = ?",
                Boolean.class,
                parts.gun))
        .isTrue();
    assertThat(waiting.findWaiting()).hasSize(1);
  }

  @Test
  void aRunAfterAFailedAnnouncement_writesTheFeedEntryAndRemovesTheNote() {
    failOnce();
    anImport(_ -> saveShield());
    UUID note = waiting.findWaiting().getFirst();
    final long before = feedEntries();

    settleWaiting();

    assertThat(feedEntries()).isEqualTo(before + 1);
    assertThat(waiting.findWaiting()).isEmpty();
    assertThat(rechecks.settle(note)).as("a settled note is not done twice").isFalse();
    assertThat(feedEntries()).isEqualTo(before + 1);
  }

  @Test
  void aNoteThatFails_staysAndMakesTheRunAFailure_whileTheOthersAreSettled() {
    failOnce();
    anImport(_ -> saveShield());
    UUID broken = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO loadout_status_recheck (id, judged, noted_at) VALUES (?, '{', '2020-01-01Z')",
        broken);
    try {
      SimpleMeterRegistry registry = settleWaiting();

      assertThat(waiting.findWaiting()).containsExactly(broken);
      assertThat(waiting.findOldestNotedAt()).contains(Instant.parse("2020-01-01T00:00:00Z"));
      assertThat(
              registry
                  .get(MetricNames.SCHEDULED_JOB_EXECUTIONS)
                  .tag(MetricNames.TAG_JOB, "loadout_status_recheck")
                  .tag(MetricNames.TAG_OUTCOME, MetricNames.OUTCOME_FAILURE)
                  .counter()
                  .count())
          .isEqualTo(1.0);
    } finally {
      jdbc.update("DELETE FROM loadout_status_recheck WHERE id = ?", broken);
    }
  }

  @Test
  void aNoteAnotherInstanceIsAt_isLeftToIt() {
    failOnce();
    anImport(_ -> saveShield());
    UUID note = waiting.findWaiting().getFirst();

    new TransactionTemplate(transactionManager)
        .executeWithoutResult(_ -> {
          assertThat(waiting.claim(note)).isPresent();
          assertThat(rechecks.settle(note)).isFalse();
        });

    assertThat(waiting.findWaiting()).containsExactly(note);
    settleWaiting();
  }

  private void failOnce() {
    doThrow(new IllegalStateException("no announcement"))
        .doCallRealMethod()
        .when(publisher)
        .publishAfterCommit(eq(room()), any());
  }

  private @NotNull SimpleMeterRegistry settleWaiting() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    new LoadoutStatusRecheckTask(waiting, rechecks, new TaskMetrics(registry)).settleWaiting();
    return registry;
  }

  private long feedEntries() {
    Long entries =
        jdbc.queryForObject(
            "SELECT count(*) FROM exchange_change WHERE entity_key = ?",
            Long.class,
            loadout.toString());
    return entries == null ? 0 : entries;
  }

  /**
   * Runs an import that changes no loadout itself.
   *
   * @param window what happens between its last look at the loadouts and its commit
   */
  private void anImport(@NotNull Consumer<TransactionStatus> window) {
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(status -> {
          importObserver.beforeApply().applied();
          window.accept(status);
        });
  }

  private @NotNull UUID create(@NotNull String name) {
    AtomicReference<UUID> created = new AtomicReference<>();
    asTheMember(() ->
        created.set(
            commands.create(member.getId(), ship, new LoadoutCreateRequest(name, null)).id()));
    return created.get();
  }

  private void saveShield() {
    asTheMember(() ->
        commands.saveEquipment(
            member.getId(),
            loadout,
            new LoadoutEquipmentRequest(
                0L, List.of(entry(SHIELD, parts.otherShield)), null, List.of())));
  }

  /**
   * Commits a write of the member in a transaction of its own.
   *
   * @param write the write
   */
  private void asTheMember(@NotNull Runnable write) {
    TransactionTemplate own = new TransactionTemplate(transactionManager);
    own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    own.executeWithoutResult(_ -> write.run());
  }

  private @NotNull LiveSyncTopic room() {
    return LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, member.getId());
  }

  private @NotNull List<UUID> named() {
    return events.stream(LoadoutStatusesChanged.class)
        .flatMap(event -> event.loadoutIds().stream())
        .toList();
  }
}
