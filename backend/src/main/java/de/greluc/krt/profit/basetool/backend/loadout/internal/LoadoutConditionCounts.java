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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts the stale and the dormant loadouts for the monitoring. Being stale is computed over all
 * loadouts, so a count is reused for {@link #MAX_AGE}.
 */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class LoadoutConditionCounts {

  /** How long a count is reused. */
  static final Duration MAX_AGE = Duration.ofMinutes(15);

  private final LoadoutConditions conditions;
  private final Clock clock;

  private Counts last = new Counts(Instant.MIN, 0, 0);

  /**
   * The counts of one moment.
   *
   * @param at when they were counted
   * @param stale the loadouts with an entry or a paint that no longer holds
   * @param dormant the loadouts whose ship type carries none at present
   */
  public record Counts(@NotNull Instant at, long stale, long dormant) {}

  /**
   * Returns the counts, counted again when the last ones are too old.
   *
   * @return the counts
   */
  public synchronized @NotNull Counts current() {
    Instant now = clock.instant();
    if (now.minus(MAX_AGE).isBefore(last.at())) {
      return last;
    }
    List<LoadoutCondition> all = conditions.all();
    last =
        new Counts(
            now,
            all.stream().filter(LoadoutCondition::stale).count(),
            all.stream().filter(LoadoutCondition::dormant).count());
    return last;
  }
}
