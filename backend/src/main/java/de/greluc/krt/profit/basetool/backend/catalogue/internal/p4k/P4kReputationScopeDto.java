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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A reputation scope of the catalogue: one track of reputation with its ladder of standings
 * (REQ-P4K-089), each value with its origin (REQ-P4K-114).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param scopeName the scope's own name in the game data
 * @param name the display name, a game text
 * @param initialReputation the reputation a player starts the scope with
 * @param reputationCeiling the highest reputation the scope reaches
 * @param standingGuids the GUIDs of the scope's standings in ladder order, a dangling link read as
 *     {@code null}; {@code null} when the catalogue states no ladder
 * @param standingsOrigin the strictest origin of the ladder and its links
 */
public record P4kReputationScopeDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @NotNull P4kSourced<String> scopeName,
    @Nullable P4kLocalisedText name,
    @NotNull P4kSourced<Long> initialReputation,
    @NotNull P4kSourced<Long> reputationCeiling,
    @Nullable List<String> standingGuids,
    @NotNull P4kValueOrigin standingsOrigin)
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
