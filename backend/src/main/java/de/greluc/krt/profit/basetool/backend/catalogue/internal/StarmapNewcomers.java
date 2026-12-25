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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Tells whether a starmap object came into the game after another one left it, so that it may be
 * the same place under a new GUID (REQ-P4K-116).
 */
@Component
@RequiredArgsConstructor
class StarmapNewcomers {

  private final P4kImportRunRepository runRepository;

  /**
   * Whether the last APPLY that listed a vanished object judged the whole starmap and did not know
   * another object as one of the game: that one was stored by a later run, or carries the stamp of
   * a sweep no later than that APPLY.
   *
   * @param tree the starmap tree after the run's reconciliation
   * @param guid the GUID of the object the run lists
   * @param vanishedGuid the GUID of the object that left the game, or {@code null}
   * @return {@code false} also when the stored rows do not tell
   */
  boolean isNew(@NotNull P4kStarmapTree tree, @NotNull UUID guid, @Nullable UUID vanishedGuid) {
    StarmapObject object = tree.object(guid);
    StarmapObject vanished = tree.object(vanishedGuid);
    if (object == null || vanished == null || !isJudged(vanished.getP4kSeenRunId())) {
      return false;
    }
    Instant listedAt = vanished.getP4kSyncedAt();
    if (listedAt == null) {
      return false;
    }
    StarmapMatchFacts facts = tree.facts().get(guid);
    Instant stampedAt = facts == null ? null : facts.stampedAt();
    return (stampedAt != null && !stampedAt.isAfter(listedAt))
        || isStoredAfter(object.getCreatedAt(), listedAt);
  }

  /**
   * Whether a run compared every starmap object with its catalogue, so an object it did not list
   * was not in the game.
   *
   * @param runId the run, or {@code null}
   * @return {@code false} also for an unknown run
   */
  private boolean isJudged(@Nullable UUID runId) {
    return runId != null
        && runRepository
            .findById(runId)
            .filter(run -> run.isJudged(P4kKind.STARMAP_OBJECT))
            .isPresent();
  }

  /**
   * Whether an object was stored by a run after a given APPLY. An object a run adds is stored after
   * that run's own time, so the next run's time is the bound.
   *
   * @param storedAt when the object was stored, {@code null} for one a preview adds
   * @param appliedAt the time of the APPLY
   * @return {@code true} for an object of a later run
   */
  private boolean isStoredAfter(@Nullable Instant storedAt, @NotNull Instant appliedAt) {
    return storedAt == null
        || runRepository
            .findFirstByAppliedAtAfterOrderByAppliedAt(appliedAt)
            .filter(next -> !storedAt.isBefore(next.getAppliedAt()))
            .isPresent();
  }
}
