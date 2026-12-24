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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.patchchange.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes the reports that stopped counting (REQ-TRADE-123). */
@Service
@RequiredArgsConstructor
class StopRatingCleanup {

  private static final List<RatingScale> ENDED_BY_PATCH =
      Arrays.stream(RatingScale.values()).filter(RatingScale::endsWithPatch).toList();

  private final StopRatingRepository reports;
  private final LatestPatchChange patches;
  private final TradeRouteProperties properties;
  private final AuditRecorder auditRecorder;
  private final Clock clock;

  /**
   * Deletes the reports past their lifetime, then those a patch change ended.
   *
   * @return how many were deleted
   */
  @Transactional
  int run() {
    Instant now = clock.instant();
    RatingLife life = new RatingLife(properties.ratings(), now, null);
    int byAge =
        Arrays.stream(RatingScale.values())
            .mapToInt(scale -> reports.deleteReportedBefore(Set.of(scale), life.oldest(scale)))
            .sum();
    int byPatch =
        patches
            .liveSince(now)
            .map(live -> reports.deleteReportedBefore(ENDED_BY_PATCH, live))
            .orElse(0);
    if (byAge + byPatch > 0) {
      auditRecorder.record(
          TradeRouteAuditEventType.STOP_RATING_CLEANUP_FINISHED,
          null,
          null,
          null,
          AuditDetails.of("endedByAge", byAge).with("endedByPatch", byPatch));
    }
    return byAge + byPatch;
  }
}
