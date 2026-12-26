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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reports on a shared loadout, their closing and a sharing ban at the same time as each other or as
 * a merge or a deletion of the owner's or the reporter's account: nothing deadlocks, a report names
 * the account that stays, a deleted reporter leaves no text behind, and no open report is left that
 * nobody was told of (REQ-LOADOUT-041, REQ-LOADOUT-050).
 */
@SpringBootTest
@RecordApplicationEvents
class LoadoutReportAccountRaceTest {

  @Autowired private LoadoutShareReportService reporting;
  @Autowired private LoadoutShareModeration moderation;
  @Autowired private SharingBanAdministration banning;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private LoadoutShareService sharing;
  @Autowired private UserAccountMergeService accountMerge;
  @Autowired private UserDeletionService accountDeletion;
  @Autowired private RoleRepository roles;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  /** Removes the members with their ships, loadouts, shares and reports. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private HangarFixtures members;
  private ShipType type;
  private User owner;
  private User survivor;
  private User admin;
  private User reporter;

  @BeforeEach
  void seed() {
    members =
        HangarFixtures.of(context)
            .withTag("ReportAccounts" + UUID.randomUUID())
            .withCommitted(committed);
    type =
        new TransactionTemplate(transactions)
            .execute(_ -> LoadoutFixtures.of(context).withPorts(members.shipType("Gladius", true)));
    owner = members.user("owner", user -> user.setInKeycloak(false));
    survivor = members.user("survivor");
    reporter = members.user("reporter", user -> user.setInKeycloak(false));
    admin =
        members.user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()));
  }

  @AfterEach
  void forgetTheDeletions() {
    jdbc.update("DELETE FROM erased_account WHERE id IN (?, ?)", owner.getId(), reporter.getId());
  }

  @Test
  void aReportStoredDuringTheMergeOfItsOwner_namesTheAccountThatStays() throws Exception {
    Shared shared = shared(members.ship(owner, type).getId());

    List<Throwable> failures =
        crossed(
            () -> openReport(shared.loadout(), reporter),
            () -> report(shared, reporter),
            this::merge);

    assertThat(failures).containsOnlyNulls();
    assertThat(ownersInReports(shared)).containsExactly(survivor.getId());
  }

  @Test
  void aReportThatWaitsForTheMergeOfItsOwner_namesTheAccountThatStays() throws Exception {
    Shared shared = shared(members.ship(owner, type).getId());

    Throwable failure = whileUncommitted(this::merge, () -> report(shared, reporter));

    assertThat(failure).isNull();
    assertThat(ownersInReports(shared)).containsExactly(survivor.getId());
  }

  @Test
  void aReportOnALoanerTheMergeDrops_doesNotDeadlockWithTheMerge() throws Exception {
    loaner(survivor);
    Shared shared = shared(loaner(owner));

    List<Throwable> failures =
        crossed(
            () -> openReport(shared.loadout(), reporter),
            () -> report(shared, reporter),
            this::merge);

    assertThat(failures).containsOnlyNulls();
    assertThat(ownersInReports(shared)).containsExactly(survivor.getId());
  }

  @Test
  void aClosingThatWaitsForAReport_isRefusedForTheNumberItDidNotSee() throws Exception {
    Shared shared = shared(members.ship(owner, type).getId());
    report(shared, reporter);
    User second = members.user("second");

    List<Throwable> failures =
        crossed(
            () -> openReport(shared.loadout(), second),
            () -> report(shared, second),
            () -> close(shared, 1));

    assertThat(failures.getFirst()).isNull();
    assertThat(failures.getLast()).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(ownersInReports(shared)).hasSize(2);
  }

  @Test
  void aReportThatWaitsForAClosing_tellsTheAdministratorsAgain() throws Exception {
    Shared shared = shared(members.ship(owner, type).getId());
    report(shared, reporter);

    Throwable failure =
        whileUncommitted(() -> close(shared, 1), () -> report(shared, members.user("second")));

    assertThat(failure).isNull();
    assertThat(
            events.stream(NoticeEvent.class)
                .filter(
                    notice -> notice.eventType() == NotificationEventType.LOADOUT_SHARE_REPORTED))
        .hasSize(2);
  }

  @Test
  void aClosingDuringTheDeletionOfTheOwner_doesNotDeadlock_andFindsNoReport() throws Exception {
    UUID ship = members.ship(owner, type).getId();
    Shared shared = shared(ship);
    report(shared, reporter);

    List<Throwable> failures =
        crossed(
            () -> jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", ship),
            () -> delete(owner),
            () -> close(shared, 1));

    assertThat(failures.getFirst()).isNull();
    assertThat(failures.getLast()).isInstanceOf(NotFoundException.class);
  }

  @Test
  void aReportDuringTheDeletionOfItsReporter_leavesNoText() throws Exception {
    Shared shared = shared(members.ship(owner, type).getId());

    List<Throwable> failures =
        crossed(
            () -> holdAccount(reporter),
            () -> delete(reporter),
            () ->
                reporting.report(
                    reporter.getId(), new LoadoutShareReportRequest(shared.code(), "Spam")));

    assertThat(failures.getFirst()).isNull();
    assertThat(
            jdbc.queryForList(
                "SELECT report_text FROM loadout_share_report WHERE loadout_id = ?",
                String.class,
                shared.loadout()))
        .isEmpty();
    assertThat(failures.getLast()).isInstanceOf(NotFoundException.class);
  }

  @Test
  void aBanThatWaitsForTheDeletionOfTheMember_findsNoMember() throws Exception {
    Throwable failure = whileUncommitted(() -> delete(owner), () -> banning.set(owner.getId()));

    assertThat(failure).isInstanceOf(NotFoundException.class);
  }

  /** A shared loadout. */
  private record Shared(UUID loadout, String code) {}

  private Shared shared(UUID ship) {
    UUID loadout =
        loadouts.create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null)).id();
    return new Shared(loadout, sharing.share(owner.getId(), loadout).code());
  }

  private UUID loaner(User holder) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO ship (id, version, created_at, updated_at, ship_type_id, fitted, owner_id,
                          owning_org_unit_version, origin, origin_locked, loaner_granting_types)
        VALUES (?, 0, now(), now(), ?, FALSE, ?, 0, 'LOANER', FALSE, '{}')
        """,
        id,
        type.getId(),
        holder.getId());
    return id;
  }

  private void report(Shared shared, User by) {
    reporting.report(by.getId(), new LoadoutShareReportRequest(shared.code(), null));
  }

  private void close(Shared shared, int seen) {
    moderation.close(
        shared.loadout(), new LoadoutReportsCloseRequest(LoadoutReportOutcome.REJECTED, seen));
  }

  private void merge() {
    accountMerge.merge(owner.getId(), survivor.getId(), admin.getId());
  }

  private void delete(User leaving) {
    accountDeletion.deleteUser(
        leaving.getId(),
        UserDeletionService.KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
  }

  /** Locks the account row as a foreign key does, for which only its removal waits. */
  private void holdAccount(User account) {
    jdbc.queryForList("SELECT id FROM app_user WHERE id = ? FOR KEY SHARE", account.getId());
  }

  /**
   * Stores an open report on the loadout about a bystander, for which another report of the same
   * reporter waits.
   */
  private void openReport(UUID loadout, User by) {
    jdbc.update(
        """
        INSERT INTO loadout_share_report
            (id, loadout_id, reported_name, ship_type_name, owner_id, reporter_id, reported_at)
        VALUES (?, ?, 'Escort', 'Gladius', ?, ?, now())
        """,
        UUID.randomUUID(),
        loadout,
        admin.getId(),
        by.getId());
  }

  private List<UUID> ownersInReports(Shared shared) {
    return jdbc.queryForList(
        "SELECT owner_id FROM loadout_share_report WHERE loadout_id = ?",
        UUID.class,
        shared.loadout());
  }

  /**
   * Starts a write while another one is not committed, and commits the other one once the write
   * waits for it.
   *
   * @param holder the write that is held open
   * @param waiter the write that starts meanwhile
   * @return what the second write threw, or {@code null}
   */
  private Throwable whileUncommitted(Runnable holder, Runnable waiter) throws Exception {
    try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
      Future<Throwable> waiting =
          new TransactionTemplate(transactions)
              .execute(_ -> {
                holder.run();
                Future<Throwable> started = pool.submit(() -> catchThrowable(waiter::run));
                WaitingWriters.awaitOne(jdbc);
                return started;
              });
      return waiting.get(WaitingWriters.TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
  }

  /**
   * Stops a write in the middle, starts a second one, and lets both go on once the second waits for
   * the first or is done.
   *
   * @param blocker takes what the first write has to wait for; it is rolled back
   * @param first the write that is stopped
   * @param second the write that starts meanwhile
   * @return what the two writes threw, {@code null} for one that went well
   */
  private List<Throwable> crossed(Runnable blocker, Runnable first, Runnable second)
      throws Exception {
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      List<Future<Throwable>> running =
          new TransactionTemplate(transactions)
              .execute(status -> {
                status.setRollbackOnly();
                blocker.run();
                Future<Throwable> stopped = pool.submit(() -> catchThrowable(first::run));
                WaitingWriters.awaitOne(jdbc);
                Future<Throwable> crossing = pool.submit(() -> catchThrowable(second::run));
                WaitingWriters.awaitChain(jdbc, crossing::isDone);
                return List.of(stopped, crossing);
              });
      Throwable one = running.getFirst().get(WaitingWriters.TIMEOUT_SECONDS, TimeUnit.SECONDS);
      Throwable two = running.getLast().get(WaitingWriters.TIMEOUT_SECONDS, TimeUnit.SECONDS);
      return Arrays.asList(one, two);
    }
  }
}
