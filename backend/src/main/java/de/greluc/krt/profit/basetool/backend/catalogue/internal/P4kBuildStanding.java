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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where a catalogue's Build stands against the highest change number an applied run carries
 * (REQ-P4K-004, REQ-P4K-106). Within the LIVE Channel the change number is monotonic, so a lower
 * number is an older Build.
 */
public enum P4kBuildStanding {

  /** Newer than every applied run, or no run is applied yet. */
  NEWER,

  /** The Build of the newest applied run; an APPLY needs the admin's override (REQ-P4K-106). */
  ALREADY_APPLIED,

  /** Older than the newest applied run; an APPLY is refused (REQ-P4K-004). */
  OLDER;

  /**
   * Compares a change number with the highest applied one.
   *
   * @param changeNumber the catalogue's change number
   * @param highestApplied the highest change number an applied run carries, or {@code null} before
   *     the first run
   * @return the standing
   */
  @NotNull
  public static P4kBuildStanding of(long changeNumber, @Nullable Long highestApplied) {
    if (highestApplied == null || changeNumber > highestApplied) {
      return NEWER;
    }
    return changeNumber == highestApplied ? ALREADY_APPLIED : OLDER;
  }
}
