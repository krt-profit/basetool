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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the tab „Revisionen" of the page „Loaner-Matrix" and its banner (REQ-HANGAR-026,
 * REQ-HANGAR-029, REQ-HANGAR-033); the waiting revision's diff names the pair overrides each row
 * affects, its line „Wirkung" is the dry run of applying it, both computed on every read
 * (REQ-HANGAR-037, REQ-HANGAR-038), and the history marks the revisions an administrator may put in
 * force again (REQ-HANGAR-039).
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixOverviewService {

  /** Most revisions the tab lists; at the article's pace of a few a year, every one. */
  public static final int MAX_LISTED_REVISIONS = 100;

  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixApplicationRepository applications;
  private final LoanerMatrixAttempts attempts;
  private final LoanerMatrixSchedule schedule;
  private final LoanerMatrixProperties properties;
  private final LoanerMatrixTextReads texts;
  private final LoanerMatrixStates states;
  private final LoanerRevisionImpacts impacts;
  private final LoanerDiffRows diffRows;
  private final LoanerRollbackTargets rollbackTargets;
  private final LoanerPairsService pairs;

  /**
   * Reads the last read, the next scheduled one, the waiting revision with its diff, the revision
   * in force, the kept revisions with their states and without any raw body, and the open texts of
   * the newest revision.
   *
   * @return the tab's content
   */
  @Transactional(readOnly = true)
  public @NotNull LoanerMatrixOverviewDto overview() {
    ExternalSyncRun latest = attempts.latest();
    Instant nextReadAt =
        latest == null || !Boolean.TRUE.equals(properties.schedulerEnabled())
            ? null
            : schedule.regularNext(
                new AttemptSchedule.LastAttempt(latest.getId(), latest.getStartedAt()));
    LoanerMatrixState state = states.current();
    List<LoanerMatrixRevisionDto> listed =
        revisions.findSummaries(PageRequest.of(0, MAX_LISTED_REVISIONS));
    return new LoanerMatrixOverviewDto(
        latest == null ? null : SyncRunDto.from(latest),
        nextReadAt,
        pending(state),
        applied(state),
        revisions.count(),
        history(listed, state),
        texts.count(),
        pairs.grantingTypeCount(),
        listed.isEmpty() ? List.of() : texts.openTextsOf(listed.getFirst().id()));
  }

  /**
   * Reads the revision that waits, for the banner „Loaner-Matrix wartet".
   *
   * @return the waiting revision with its reason, or {@code null} when none waits
   */
  @Transactional(readOnly = true)
  public @Nullable LoanerMatrixWaitingDto waiting() {
    return states.current().waiting();
  }

  /**
   * Builds the waiting revision's frame with the dry run of applying it under the current mappings
   * and overrides; nothing is stored or written.
   *
   * @param state the matrix as it stands
   * @return the frame, or {@code null} when none waits
   */
  private @Nullable LoanerMatrixPendingDto pending(@NotNull LoanerMatrixState state) {
    LoanerMatrixWaitingDto waiting = state.waiting();
    LoanerMatrixState.Pending pending = state.pending();
    if (waiting == null || pending == null) {
      return null;
    }
    LoanerDiffRows.Diff diff = diffRows.of(state.appliedMatrix(), pending);
    return new LoanerMatrixPendingDto(
        waiting, diff.added(), diff.dropped(), impacts.of(pending.matrix()));
  }

  /**
   * Builds the revision in force.
   *
   * @param state the matrix as it stands
   * @return the revision in force with its application, or {@code null} before the first
   */
  private static @Nullable LoanerMatrixAppliedDto applied(@NotNull LoanerMatrixState state) {
    LoanerMatrixState.InForce inForce = state.inForce();
    return inForce == null
        ? null
        : new LoanerMatrixAppliedDto(
            LoanerMatrixRevisionDto.of(inForce.revision()),
            LoanerApplicationDto.of(inForce.application()));
  }

  /**
   * Gives each listed revision its state, its last application and whether an administrator may put
   * it in force again.
   *
   * @param listed the listed revisions, newest first
   * @param state the matrix as it stands
   * @return the history entries in the same order
   */
  private @NotNull List<LoanerRevisionHistoryDto> history(
      @NotNull List<LoanerMatrixRevisionDto> listed, @NotNull LoanerMatrixState state) {
    Map<UUID, LoanerMatrixApplication> lastApplied =
        applications.findLatestPerRevision().stream()
            .collect(Collectors.toMap(LoanerMatrixApplication::getRevisionId, Function.identity()));
    LoanerMatrixState.InForce inForce = state.inForce();
    UUID inForceId = inForce == null ? null : inForce.revision().getId();
    LoanerMatrixWaitingDto waiting = state.waiting();
    UUID waitingId = waiting == null ? null : waiting.revision().id();
    Set<UUID> applicable =
        rollbackTargets.applicable(
            state, listed.stream().map(LoanerMatrixRevisionDto::id).toList());
    return listed.stream()
        .map(revision -> {
          LoanerMatrixApplication application = lastApplied.get(revision.id());
          return new LoanerRevisionHistoryDto(
              revision,
              stateOf(revision.id(), inForceId, waitingId, application != null),
              application == null ? null : LoanerApplicationDto.of(application),
              applicable.contains(revision.id()));
        })
        .toList();
  }

  /**
   * Names a listed revision's state.
   *
   * @param id the revision
   * @param inForceId the revision in force, or {@code null}
   * @param waitingId the waiting revision, or {@code null}
   * @param everApplied whether an application names it
   * @return its state, or {@code null} for a revision never applied that no longer waits
   */
  private static @Nullable LoanerRevisionState stateOf(
      @NotNull UUID id, @Nullable UUID inForceId, @Nullable UUID waitingId, boolean everApplied) {
    if (id.equals(inForceId)) {
      return LoanerRevisionState.APPLIED;
    }
    if (id.equals(waitingId)) {
      return LoanerRevisionState.WAITING;
    }
    return everApplied ? LoanerRevisionState.PREVIOUSLY_APPLIED : null;
  }
}
