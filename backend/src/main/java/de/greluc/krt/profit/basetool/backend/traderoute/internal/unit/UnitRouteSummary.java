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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitReferenceDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A unit route as the list shows it.
 *
 * @param id its id
 * @param unit the unit that keeps it
 * @param contributorName what the member who added it is called, or {@code null} once the account
 *     is gone
 * @param own whether the caller added it
 * @param manageable whether the caller may rename, update and delete it (REQ-TRADE-095)
 * @param name what the unit calls it
 * @param note the note, or {@code null}
 * @param title its stops in order
 * @param stops how many stops it has
 * @param ships how many ships fly it
 * @param profit its profit in aUEC when it was stored
 * @param seconds its duration then; {@code null} when unknown
 * @param profitPerHour its profit per hour then; {@code null} when unknown
 * @param cautiousProfit its cautious profit then in aUEC (REQ-TRADE-200)
 * @param cautiousProfitPerHour its cautious profit per hour then; {@code null} when unknown
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of request and stops
 * @param snapshotAt when request and stops were stored
 */
public record UnitRouteSummary(
    @NotNull UUID id,
    @NotNull OrgUnitReferenceDto unit,
    @Nullable String contributorName,
    boolean own,
    boolean manageable,
    @NotNull String name,
    @Nullable String note,
    @NotNull String title,
    int stops,
    int ships,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal cautiousProfit,
    @Nullable BigDecimal cautiousProfitPerHour,
    long labelVersion,
    long contentVersion,
    @NotNull Instant snapshotAt) {

  /**
   * Adds what the caller may do to a listed route.
   *
   * @param line the listed route
   * @param own whether the caller added it
   * @param manageable whether the caller may change it
   * @return the summary
   */
  @NotNull
  static UnitRouteSummary of(@NotNull UnitRouteLine line, boolean own, boolean manageable) {
    OrgUnit unit = line.unit();
    OrgUnitReferenceDto owner =
        new OrgUnitReferenceDto(unit.getId(), unit.getName(), unit.getShorthand(), unit.getKind());
    return new UnitRouteSummary(
        line.id(),
        owner,
        line.contributorName(),
        own,
        manageable,
        line.name(),
        line.note(),
        line.title(),
        line.stops(),
        line.ships(),
        line.profit(),
        line.seconds(),
        line.profitPerHour(),
        line.cautiousProfit(),
        line.cautiousProfitPerHour(),
        line.labelVersion(),
        line.contentVersion(),
        line.snapshotAt());
  }
}
