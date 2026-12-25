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

import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.platform.api.KeyedWindowBudget;
import java.time.Duration;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * How many reports a member may make within an hour, of all kinds together (REQ-LOADOUT-049). This
 * instance holds the counts.
 */
@Component
class LoadoutReportBudget {

  private static final Duration PERIOD = Duration.ofHours(1);
  private static final String SPENT = "problem.loadout_report_limit.detail";

  private final KeyedWindowBudget<UUID> budget;

  /**
   * Creates the budget, full for every member.
   *
   * @param properties its size
   */
  LoadoutReportBudget(@NotNull LoadoutProperties properties) {
    budget = new KeyedWindowBudget<>(properties.reportsPerHour(), PERIOD);
  }

  /**
   * Spends one report of a member.
   *
   * @param memberId the member
   * @throws RateLimitExceededException when none is left
   */
  void spend(@NotNull UUID memberId) {
    long retryAfterSeconds = budget.spend(memberId);
    if (retryAfterSeconds > 0) {
      throw new RateLimitExceededException(SPENT, retryAfterSeconds);
    }
  }
}
