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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Tells which applied imports compared the whole starmap with their catalogue, so an object they
 * did not list was not in the game (REQ-P4K-116).
 */
@Component
@RequiredArgsConstructor
class StarmapRunHistory {

  private final P4kImportRunRepository runRepository;

  /**
   * Returns the APPLY directly before a run, when that one compared the whole starmap.
   *
   * @param runId the run, or {@code null} for a preview, which is no run
   * @return the APPLY's id, or {@code null} for none and for one that could not compare every
   *     object
   */
  @Nullable
  UUID precedingComparison(@Nullable UUID runId) {
    return runRepository.findTop2ByOrderByAppliedAtDesc().stream()
        .filter(run -> !Objects.equals(run.getId(), runId))
        .findFirst()
        .filter(run -> run.isJudged(P4kKind.STARMAP_OBJECT))
        .map(P4kImportRun::getId)
        .orElse(null);
  }

  /**
   * Returns the newest APPLY that compared the whole starmap and every later one.
   *
   * @return their ids, none before the first such APPLY
   */
  @NotNull
  Set<UUID> sinceNewestComparison() {
    return runRepository.findIdsSinceNewest(P4kKind.STARMAP_OBJECT, P4kSweepOutcome.judged());
  }
}
