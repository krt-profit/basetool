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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A reputation standing of the catalogue, one rank of a reputation scope's ladder (REQ-P4K-089),
 * each value with its origin (REQ-P4K-114).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param recordName the standing's own name in the game data, e.g. {@code Neutral}
 * @param name the display name, a game text
 * @param perkDescription the text of what the standing unlocks, a game text
 * @param minReputation the reputation from which a member holds the standing
 * @param gated whether the standing is reached only through a gate, not by reputation alone
 * @param driftReputation the reputation the standing drifts by
 * @param driftTimeHours the hours after which the drift applies
 */
public record P4kReputationStandingDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @NotNull P4kSourced<String> recordName,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText perkDescription,
    @NotNull P4kSourced<Long> minReputation,
    @NotNull P4kSourced<Boolean> gated,
    @NotNull P4kSourced<Long> driftReputation,
    @NotNull P4kSourced<Double> driftTimeHours)
    implements P4kRecord {

  /**
   * Returns no name for the change report, because the display name is a game text (REQ-P4K-033).
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public String reportName() {
    return null;
  }
}
