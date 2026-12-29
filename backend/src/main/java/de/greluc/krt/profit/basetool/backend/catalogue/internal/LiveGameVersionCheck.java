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

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Asks UEX for the live game version on behalf of a price or price range run (REQ-TRADE-199). */
@Component
@RequiredArgsConstructor
public class LiveGameVersionCheck {

  private final UexClient uexClient;
  private final SyncRunService syncRuns;

  /**
   * Asks UEX for the live version and records it with the running attempt, from where {@link
   * LiveGameVersions} reads it. Without an answer the last recorded version stays the live one.
   *
   * @return the version, or {@code null} when UEX names none
   */
  @Nullable
  String check() {
    String version = uexClient.getLiveGameVersion();
    if (version != null) {
      syncRuns.recordGameVersion(version);
    }
    return version;
  }
}
