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

import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Decides which values of the calculator are disputed (REQ-LCALC-011). Callers hold a transaction,
 * and for a write the lock of the ship type's reports.
 */
@Component
@RequiredArgsConstructor
class LoadoutDisputes {

  private static final int AGREEING_MEMBERS = 3;

  /** How far a reported number may be off without counting, as a part of the calculator's value. */
  private static final double TOLERANCE = 0.02;

  private final LoadoutValueReportRepository reports;
  private final DisputedValueRepository disputed;
  private final LoadoutTypeSignals signals;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  /**
   * Lists the disputed values of a ship type.
   *
   * @param shipTypeId the ship type
   * @param buildVersion the Build, or {@code null} before the first import
   * @return the values
   */
  @NotNull
  @Unmodifiable
  Set<LoadoutValueKind> of(@NotNull UUID shipTypeId, @Nullable String buildVersion) {
    return buildVersion == null
        ? Set.of()
        : Set.copyOf(
            disputed.findValues(shipTypeId, buildVersion, LoadoutCalculator.FORMULA_VERSION));
  }

  /**
   * Marks a value once enough members reported it off in the same direction, and tells the
   * administrators and the open loadout pages of a new mark.
   *
   * @param reported the value
   * @param shipType the name of its ship type
   */
  void weigh(@NotNull ReportedValue reported, @NotNull String shipType) {
    List<LoadoutValueReport> counted = reports.findNotRejected(reported);
    if (reporters(counted, 1) < AGREEING_MEMBERS && reporters(counted, -1) < AGREEING_MEMBERS) {
      return;
    }
    int marked =
        disputed.mark(
            reported.shipTypeId(),
            reported.value().name(),
            reported.buildVersion(),
            reported.formulaVersion(),
            clock.instant());
    if (marked > 0) {
      eventPublisher.publishEvent(LoadoutNotices.valueDisputed(reported.shipTypeId(), shipType));
      signals.changed(List.of(reported.shipTypeId()));
    }
  }

  /**
   * Takes the mark from a value and tells the open loadout pages when it carried one.
   *
   * @param reported the value
   */
  void settle(@NotNull ReportedValue reported) {
    if (disputed.unmark(reported) > 0) {
      signals.changed(List.of(reported.shipTypeId()));
    }
  }

  private static long reporters(@NotNull List<LoadoutValueReport> reports, int direction) {
    return reports.stream()
        .filter(report -> direction(report.getCalculated(), report.getShown()) == direction)
        .map(LoadoutValueReport::getReporterId)
        .distinct()
        .count();
  }

  /**
   * Tells on which side of the calculator's value a reported number lies.
   *
   * @param calculated the calculator's value
   * @param shown the reported number
   * @return {@code 1} above, {@code -1} below, {@code 0} within the tolerance
   */
  static int direction(double calculated, double shown) {
    double off = shown - calculated;
    return Math.abs(off) > Math.abs(calculated) * TOLERANCE ? (int) Math.signum(off) : 0;
  }
}
