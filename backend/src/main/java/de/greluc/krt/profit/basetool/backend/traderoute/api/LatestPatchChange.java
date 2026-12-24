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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.time.Instant;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/**
 * Tells since when the running patch is live (REQ-PATCH-003); the module that records the patch
 * changes implements it.
 */
public interface LatestPatchChange {

  /**
   * Finds the newest patch change that is live.
   *
   * @param now the time to ask for
   * @return its live time, or nothing when none went live yet
   */
  @NotNull
  Optional<Instant> liveSince(@NotNull Instant now);
}
