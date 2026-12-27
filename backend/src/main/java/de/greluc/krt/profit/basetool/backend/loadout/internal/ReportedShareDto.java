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

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The open reports of one shared loadout, for administrators (REQ-LOADOUT-043). The earliest report
 * stands for them.
 *
 * @param loadoutId the loadout
 * @param reportedName its name at the time of the earliest report
 * @param currentName its name today, or {@code null} when the loadout is gone
 * @param shipTypeName the name of the ship's type at the time of that report
 * @param owner the loadout's owner
 * @param reporter who made that report, or {@code null} when the account is gone
 * @param text the reporter's sentence, or {@code null}
 * @param reportedAt when that report was made
 * @param openReports how many reports are open, that one included
 * @param shared whether the loadout is shared now
 */
public record ReportedShareDto(
    @NotNull UUID loadoutId,
    @NotNull String reportedName,
    @Nullable String currentName,
    @NotNull String shipTypeName,
    @NotNull ReportMemberDto owner,
    @Nullable ReportMemberDto reporter,
    @Nullable String text,
    @NotNull Instant reportedAt,
    long openReports,
    boolean shared) {

  /**
   * Names neither a loadout nor the text.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "ReportedShareDto[loadoutId=" + loadoutId + ", openReports=" + openReports + "]";
  }
}
