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

import java.time.Instant;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

/**
 * The live game version as the price and price range runs know it (REQ-TRADE-199).
 *
 * @param name the version, or {@code null} before the first run that named one
 * @param seenAt when the runs first named it without another version since, or {@code null} with
 *     the name
 */
public record LiveGameVersion(@Nullable String name, @Nullable Instant seenAt) {

  /** Nothing is known before the first run. */
  public static final LiveGameVersion UNKNOWN = new LiveGameVersion(null, null);

  /**
   * Whether a price row was last reported in this version.
   *
   * @param version the game version of the row's last report, or {@code null} while it is unknown
   * @return {@code true} for the same version
   */
  @Contract("null -> false")
  boolean is(@Nullable String version) {
    return version != null && version.equals(name);
  }

  /**
   * Whether a price row counts as last reported before this version. A row of another or an unknown
   * version does until a report since this version was first seen, even when that is in doubt.
   *
   * @param version the game version of the row's last report, or {@code null} while it is unknown
   * @param reportedAt the time of the row's last report, or {@code null} when UEX sent none
   * @return {@code true} unless the row is of this version, was reported since this one was first
   *     seen, or no version is known yet
   */
  public boolean outdates(@Nullable String version, @Nullable Instant reportedAt) {
    return seenAt != null && !is(version) && (reportedAt == null || reportedAt.isBefore(seenAt));
  }
}
