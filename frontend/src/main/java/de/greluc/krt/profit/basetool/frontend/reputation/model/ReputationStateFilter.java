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

package de.greluc.krt.profit.basetool.frontend.reputation.model;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The segment of a reputation list that keeps rows by whether the member recorded a standing
 * (REQ-REP-006); no segment keeps every row.
 */
public enum ReputationStateFilter {
  /** Keeps the scopes the member recorded a standing for. */
  RECORDED,

  /** Keeps the scopes the member recorded no standing for. */
  OPEN;

  /**
   * Reads the segment from its query value.
   *
   * @param raw the {@code state} query value, compared by constant name
   * @return the segment, or {@code null} for a blank or unknown value, which keeps every row
   */
  public static @Nullable ReputationStateFilter parse(@Nullable String raw) {
    if (raw == null) {
      return null;
    }
    return Arrays.stream(values()).filter(s -> s.name().equals(raw)).findFirst().orElse(null);
  }

  /**
   * Tells whether this segment keeps a row.
   *
   * @param row the row
   * @return {@code true} when the row's recorded state matches the segment
   */
  public boolean keeps(@NotNull ReputationRow row) {
    return switch (this) {
      case RECORDED -> row.recorded();
      case OPEN -> !row.recorded();
    };
  }
}
