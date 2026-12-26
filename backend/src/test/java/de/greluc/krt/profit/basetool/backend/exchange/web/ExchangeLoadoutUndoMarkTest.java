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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.exchange.api.events.ExchangeBulkUndoAppliedEvent;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoRun;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoRunDetailDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoRunRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoStep;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLiveSync;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLocationResolver;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.web.context.WebApplicationContext;

/**
 * What several undos in a row do with the active mark, and how a mark that had to be cleared is
 * told (REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
@RecordApplicationEvents
class ExchangeLoadoutUndoMarkTest {

  private static final String CHANGED = "CHANGED_AFTERWARDS";
  private static final String ACTIVE_GONE = "ACTIVE_LOADOUT_GONE";

  @Autowired private WebApplicationContext context;
  @Autowired private ExchangeClientRepository clients;
  @Autowired private ExchangeBulkUndoRunRepository runs;
  @Autowired private ExchangeBulkUndoStep bulkUndoStep;
  @Autowired private ExchangeBulkUndoService bulkUndo;
  @Autowired private ApplicationEvents events;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private ExchangeLiveSync liveSync;

  /** Spied by the same name as in the other exchange write tests, so they share one context. */
  @MockitoSpyBean private ExchangeLocationResolver locationResolver;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private ExchangeLoadoutStage stage;
  private ExchangeLoadoutUndoScene scene;
  private UUID cargo;
  private UUID escort;
  private UUID racing;

  @BeforeEach
  void setUp() {
    stage = new ExchangeLoadoutStage(context, committed);
    scene =
        new ExchangeLoadoutUndoScene(
            context,
            stage,
            HangarFixtures.of(context)
                .withTag("Lm" + UUID.randomUUID())
                .withCommitted(committed)
                .member("loadout-mark-undoer")
                .getId());
    cargo = scene.memberCreates("Cargo");
    escort = scene.memberCreates("Escort");
    racing = scene.memberCreates("Racing");
    scene.memberMarks(cargo);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aClearedMark_refreshesTheMembersPages() throws Exception {
    Instant start = replaceTheActiveLoadoutTheMemberThenDeletes();
    clearInvocations(liveSync);

    assertReasons(scene.undo(start), ACTIVE_GONE);

    assertThat(scene.active()).isNull();
    verify(liveSync).loadoutsChanged(scene.member);
  }

  @Test
  void aClearedMark_isNotFoundByASecondUndo() throws Exception {
    Instant start = replaceTheActiveLoadoutTheMemberThenDeletes();
    scene.undo(start);
    scene.memberMarks(racing);

    ExchangeUndoResultDto second = scene.undo(start);

    assertThat(second.restored()).isZero();
    assertReasons(second);
    assertThat(scene.active()).isEqualTo(racing);
  }

  @Test
  void aClearedMark_isAnnouncedToTheMemberOfAnAdministratorsUndo() throws Exception {
    Instant start = replaceTheActiveLoadoutTheMemberThenDeletes();
    ExchangeClient client = clients.findWithCapabilitiesByClientId(stage.client).orElseThrow();
    ExchangeBulkUndoRun run = run(client, start);

    bulkUndoStep.processMember(run, client, scene.member);

    assertThat(events.stream(ExchangeBulkUndoAppliedEvent.class))
        .containsExactly(
            new ExchangeBulkUndoAppliedEvent(
                scene.member, run.getId(), client.getDisplayName(), 1));
  }

  @Test
  void anAdministratorsUndoThatChangesNothing_isNotAnnounced() throws Exception {
    final Instant start = scene.now();
    scene.clientMarks(escort);
    scene.memberMarks(racing);
    ExchangeClient client = clients.findWithCapabilitiesByClientId(stage.client).orElseThrow();

    bulkUndoStep.processMember(run(client, start), client, scene.member);

    assertThat(scene.active()).isEqualTo(racing);
    assertThat(events.stream(ExchangeBulkUndoAppliedEvent.class)).isEmpty();
  }

  @Test
  void twoUndosInARow_bringTheMarkBack() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientMarks(racing);

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isEqualTo(escort);
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  @Test
  void threeUndosInARow_bringTheMarkBack() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientMarks(null);
    final Instant third = scene.now();
    scene.clientMarks(racing);

    assertReasons(scene.undo(third));
    assertReasons(scene.undo(second));
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  @Test
  void twoUndosInARow_bringTheMarkBack_whenTheLaterRunCreatedItsLoadout() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientMarks(scene.clientCreates("New"));

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isEqualTo(escort);
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(cargo);
    assertThat(scene.loadouts()).containsOnlyKeys("Cargo", "Escort", "Racing");
  }

  @Test
  void twoUndosInARow_bringTheMarkBack_whenTheLaterRunDeletedTheActiveLoadout() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientDeletes(escort);

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isEqualTo(scene.named("Escort"));
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  @Test
  void aLoadoutTheEarlierRunDeleted_isActiveAgain_afterTheLaterRunWasUndone() throws Exception {
    final Instant first = scene.now();
    scene.clientDeletes(cargo);
    final Instant second = scene.now();
    scene.clientMarks(racing);

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isNull();
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(scene.named("Cargo"));
  }

  @Test
  void theOlderRunUndoneFirst_bringsItsLoadoutBackInactive_andNamesTheMark() throws Exception {
    ExchangeLoadoutStage other = new ExchangeLoadoutStage(context, committed);
    final Instant start = scene.now();
    scene.changes(stage).rename(cargo, "Renamed").send();
    scene.clientDeletes(cargo);
    scene.clientMarks(other, racing);

    ExchangeUndoResultDto older = scene.undo(start);
    assertThat(older.restored()).isEqualTo(1);
    assertReasons(older);
    assertThat(older.inactiveLoadouts()).containsExactly("Cargo");
    assertThat(older.inactiveLoadoutsTotal()).isEqualTo(1);
    assertThat(scene.active()).isEqualTo(racing);
    assertReasons(scene.undo(other, start));

    assertThat(scene.loadouts()).containsOnlyKeys("Cargo", "Escort", "Racing");
    assertThat(scene.active()).isNull();
  }

  @Test
  void aDeletedLoadout_isNamedAsInactive_afterTheClientDeletedOneOfItsOwnThatWasActive()
      throws Exception {
    final Instant start = scene.now();
    scene.clientDeletes(cargo);
    UUID created = scene.clientCreates("New");
    scene.memberMarks(created);
    scene.clientDeletes(created);

    ExchangeUndoResultDto result = scene.undo(start);

    assertReasons(result);
    assertThat(result.inactiveLoadouts()).containsExactly("Cargo");
    assertThat(scene.loadouts()).containsOnlyKeys("Cargo", "Escort", "Racing");
    assertThat(scene.active()).isNull();
  }

  @Test
  void anAdministratorsUndo_keepsTheInactiveLoadoutOnTheRun_andCountsItOnce() throws Exception {
    final Instant start = scene.now();
    scene.changes(stage).rename(cargo, "Renamed").send();
    scene.clientDeletes(cargo);
    scene.memberMarks(racing);
    ExchangeClient client = clients.findWithCapabilitiesByClientId(stage.client).orElseThrow();
    ExchangeBulkUndoRun run = run(client, start);

    bulkUndoStep.processMember(run, client, scene.member);

    ExchangeBulkUndoRunDetailDto detail = bulkUndo.run(run.getId());
    assertThat(detail.run().restored()).isEqualTo(1);
    assertThat(detail.run().skipped()).isZero();
    assertThat(detail.skipped()).isEmpty();
    assertThat(detail.skippedTotal()).isZero();
    assertThat(detail.inactiveLoadouts())
        .extracting(ExchangeBulkUndoRunDetailDto.InactiveLoadout::loadout)
        .containsExactly("Cargo");
    assertThat(detail.inactiveLoadoutsTotal()).isEqualTo(1);
  }

  @Test
  void aMarkTheMemberSetBetweenTheUndos_staysTheirs() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientMarks(racing);
    scene.undo(second);
    scene.memberMarks(null);
    scene.memberMarks(escort);

    assertReasons(scene.undo(first), CHANGED);

    assertThat(scene.active()).isEqualTo(escort);
  }

  @Test
  void aMarkTheMemberSetBetweenTheRuns_staysTheirs() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    scene.memberMarks(racing);
    final Instant second = scene.now();
    scene.clientMarks(cargo);

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isEqualTo(racing);
    assertReasons(scene.undo(first), CHANGED);

    assertThat(scene.active()).isEqualTo(racing);
  }

  @Test
  void aMarkTheMemberSetWithinARun_goesWithTheRunsUndo() throws Exception {
    final Instant first = scene.now();
    scene.clientMarks(escort);
    final Instant second = scene.now();
    scene.clientMarks(null);
    scene.memberMarks(cargo);
    scene.clientMarks(racing);

    assertReasons(scene.undo(second));
    assertThat(scene.active()).isEqualTo(escort);
    assertReasons(scene.undo(first));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  @Test
  void theUndoOfAnotherClient_isNoChangeBySomebodyElse() throws Exception {
    ExchangeLoadoutStage other = new ExchangeLoadoutStage(context, committed);
    final Instant start = scene.now();
    scene.clientMarks(escort);
    scene.clientMarks(other, racing);

    assertReasons(scene.undo(other, start));
    assertThat(scene.active()).isEqualTo(escort);
    assertReasons(scene.undo(start));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  @Test
  void theUndoOfAnotherClientsRetype_isNoChangeBySomebodyElse() throws Exception {
    ExchangeLoadoutStage other = new ExchangeLoadoutStage(context, committed);
    scene.memberMarks(null);
    final Instant start = scene.now();
    scene.clientRetypes(other, other.type);
    scene.clientMarks(escort);

    assertReasons(scene.undo(other, start));
    assertThat(scene.active()).isEqualTo(escort);
    assertReasons(scene.undo(start));

    assertThat(scene.active()).isNull();
  }

  @Test
  void anUndosMoveOfTheMark_isRememberedAsLongAsTheClientsNewestWriteToTheShip() throws Exception {
    ExchangeLoadoutStage other = new ExchangeLoadoutStage(context, committed);
    boolean racingFirst = racing.toString().compareTo(escort.toString()) < 0;
    UUID renamed = racingFirst ? racing : escort;
    UUID marked = racingFirst ? escort : racing;
    final Instant start = scene.now();
    scene.changes(stage).rename(renamed, "Renamed").send();
    scene.clientMarks(other, marked);
    scene.clientDeletes(marked);
    assertReasons(scene.undo(start));
    jdbc.update(
        "DELETE FROM exchange_journal WHERE user_id = ? AND entity_key = ?",
        scene.member,
        renamed.toString());

    assertReasons(scene.undo(other, start));

    assertThat(scene.active()).isEqualTo(cargo);
  }

  /**
   * Leaves a mark of the client's whose predecessor is gone.
   *
   * @return a point in time before the client's write
   */
  private @NotNull Instant replaceTheActiveLoadoutTheMemberThenDeletes() throws Exception {
    final Instant start = scene.now();
    scene.clientMarks(escort);
    scene.memberDeletes(cargo);
    return start;
  }

  private @NotNull ExchangeBulkUndoRun run(@NotNull ExchangeClient client, @NotNull Instant since) {
    return runs.saveAndFlush(
        ExchangeBulkUndoRun.builder()
            .id(UUID.randomUUID())
            .exchangeClientId(client.getId())
            .clientId(client.getClientId())
            .since(since)
            .status(ExchangeBulkUndoStatus.RUNNING)
            .requestedBy(scene.member)
            .startedAt(Instant.now())
            .membersTotal(1)
            .build());
  }

  private static void assertReasons(
      @NotNull ExchangeUndoResultDto result, @NotNull String... reasons) {
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactlyElementsOf(List.of(reasons));
  }
}
