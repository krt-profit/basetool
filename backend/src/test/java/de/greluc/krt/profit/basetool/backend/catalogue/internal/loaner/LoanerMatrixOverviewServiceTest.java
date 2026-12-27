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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncAggregate;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSweepOutcome;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The tab „Revisionen" names the last read, the next scheduled one, the revisions with their states
 * and the newest revision's open texts (REQ-HANGAR-026, REQ-HANGAR-029, REQ-HANGAR-033).
 */
@ExtendWith(MockitoExtension.class)
class LoanerMatrixOverviewServiceTest {

  @Mock private LoanerMatrixRevisionRepository revisions;
  @Mock private LoanerMatrixAttempts attempts;
  @Mock private LoanerMatrixTextReads texts;
  @Mock private LoanerMatrixApplicationRepository applications;
  @Mock private LoanerMatrixStates states;
  @Mock private LoanerRevisionImpacts impacts;
  @Mock private LoanerDiffRows diffRows;
  @Mock private LoanerRollbackTargets rollbackTargets;
  @Mock private LoanerPairsService pairs;

  @Test
  void theOverviewNamesTheLastReadTheNextScheduledOneAndTheRevisions() {
    ExternalSyncRun run = run();
    LoanerMatrixRevisionDto revision =
        new LoanerMatrixRevisionDto(
            UUID.randomUUID(),
            "Last Updated: x",
            run.getStartedAt(),
            run.getStartedAt(),
            run.getStartedAt(),
            52);
    when(attempts.latest()).thenReturn(run);
    when(revisions.count()).thenReturn(1L);
    when(revisions.findSummaries(any())).thenReturn(List.of(revision));
    LoanerMatrixTextDto open =
        new LoanerMatrixTextDto(
            UUID.randomUUID(),
            0,
            LoanerTextKind.SHIP,
            "Odin",
            LoanerTextStatus.OPEN,
            List.of(),
            null,
            null,
            LoanerTextFlag.NO_PROPOSAL);
    when(texts.count()).thenReturn(21L);
    when(texts.openTextsOf(revision.id())).thenReturn(List.of(open));
    when(states.current()).thenReturn(new LoanerMatrixState(null, null));
    LoanerMatrixSchedule schedule = schedule(true);

    LoanerMatrixOverviewDto overview = service(schedule, true).overview();

    assertThat(overview.lastRead()).isNotNull();
    assertThat(overview.lastRead().status()).isEqualTo("SUCCESS");
    assertThat(overview.nextReadAt())
        .isEqualTo(
            schedule.regularNext(
                new AttemptSchedule.LastAttempt(run.getId(), run.getStartedAt())));
    assertThat(overview.revisionCount()).isEqualTo(1);
    assertThat(overview.revisions())
        .containsExactly(new LoanerRevisionHistoryDto(revision, null, null, false));
    assertThat(overview.pending()).isNull();
    assertThat(overview.applied()).isNull();
    assertThat(overview.textCount()).isEqualTo(21);
    assertThat(overview.openTexts()).containsExactly(open);
  }

  @Test
  void withoutAReadOrWithTheScheduleOffNoNextReadIsNamed() {
    when(revisions.findSummaries(any())).thenReturn(List.of());
    when(attempts.latest()).thenReturn(null);
    when(states.current()).thenReturn(new LoanerMatrixState(null, null));

    assertThat(service(schedule(true), true).overview().nextReadAt()).isNull();
    assertThat(service(schedule(true), true).overview().lastRead()).isNull();

    when(attempts.latest()).thenReturn(run());
    assertThat(service(schedule(false), false).overview().nextReadAt()).isNull();
  }

  private LoanerMatrixOverviewService service(LoanerMatrixSchedule schedule, boolean enabled) {
    return new LoanerMatrixOverviewService(
        revisions,
        applications,
        attempts,
        schedule,
        properties(enabled),
        texts,
        states,
        impacts,
        diffRows,
        rollbackTargets,
        pairs);
  }

  private static LoanerMatrixSchedule schedule(boolean enabled) {
    return new LoanerMatrixSchedule(properties(enabled));
  }

  private static LoanerMatrixProperties properties(boolean enabled) {
    return new LoanerMatrixProperties(
        "360003093114", Duration.ofDays(7), Duration.ofHours(12), enabled);
  }

  private static ExternalSyncRun run() {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setId(UUID.randomUUID());
    run.setSourceSystem(SyncSourceSystem.RSI);
    run.setAggregate(SyncAggregate.LOANER_MATRIX);
    run.setStatus(SyncRunStatus.SUCCESS);
    run.setStartedAt(Instant.parse("2026-11-20T08:00:00Z"));
    run.setFinishedAt(Instant.parse("2026-11-20T08:00:02Z"));
    run.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
    return run;
  }
}
