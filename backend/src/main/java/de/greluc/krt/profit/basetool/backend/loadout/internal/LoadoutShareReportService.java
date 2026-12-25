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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes a member's report about a shared loadout (REQ-LOADOUT-041). Neither the owner nor the audit
 * learns of it.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutShareReportService {

  private final SharedLoadoutOpening opening;
  private final LoadoutShareReportRepository reports;
  private final LoadoutReportBudget budget;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;
  private final Clock clock;

  /**
   * Stores a report; the first open one on a share tells the administrators.
   *
   * @param reporterId the reporter's {@code app_user.id}
   * @param request the code and the reporter's sentence
   * @throws NotFoundException when the code opens no loadout
   * @throws LoadoutReportRefusedException when the reporter's report on it is open, or the text is
   *     not allowed
   */
  public void report(@NotNull UUID reporterId, @NotNull LoadoutShareReportRequest request) {
    LoadoutLimitChecks.requireReportText(request.text());
    SharedLoadout shared = opening.open(request.code(), reporterId);
    UUID loadoutId = shared.loadout().getId();
    if (reports.existsByLoadoutIdAndReporterIdAndClosedAtIsNull(loadoutId, reporterId)) {
      throw alreadyReported();
    }
    budget.spend(reporterId);
    if (reports.lockLoadout(loadoutId).isEmpty()) {
      throw new NotFoundException(LoadoutService.LOADOUT_NOT_FOUND);
    }
    boolean first = reports.countByLoadoutIdAndClosedAtIsNull(loadoutId) == 0;
    ShipType type = shared.ship().getShipType();
    int stored =
        reports.insertIfNoneOpen(
            UUID.randomUUID(),
            loadoutId,
            shared.loadout().getName(),
            type.getName(),
            shared.ship().getOwner().getId(),
            reporterId,
            request.text(),
            clock.instant());
    if (stored == 0) {
      throw alreadyReported();
    }
    if (first) {
      eventPublisher.publishEvent(LoadoutNotices.shareReported(loadoutId, type.getName()));
    }
    liveSync.reportsChanged();
  }

  private static @NotNull LoadoutReportRefusedException alreadyReported() {
    return new LoadoutReportRefusedException(
        LoadoutReportProblemCode.LOADOUT_SHARE_ALREADY_REPORTED);
  }
}
