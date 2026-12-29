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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A shared route as the member who shares it sees it.
 *
 * @param id its id
 * @param name what the member calls it
 * @param code its share code
 * @param title its stops in order
 * @param stops how many stops it has
 * @param ships how many ships fly it
 * @param profit its profit in aUEC when it was shared
 * @param seconds its duration then; {@code null} when unknown
 * @param profitPerHour its profit per hour then; {@code null} when unknown
 * @param cautiousProfit its cautious profit then in aUEC (REQ-TRADE-200)
 * @param cautiousProfitPerHour its cautious profit per hour then; {@code null} when unknown
 * @param sharedAt when it was shared
 */
public record SharedRouteSummary(
    @NotNull UUID id,
    @NotNull String name,
    @Schema(description = "The code without hyphens, as a link to the share carries it.") @NotNull
        String code,
    @NotNull String title,
    int stops,
    int ships,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal cautiousProfit,
    @Nullable BigDecimal cautiousProfitPerHour,
    @NotNull Instant sharedAt) {

  /**
   * Joins a shared route with its code.
   *
   * @param line the shared route
   * @param code its code
   * @return the summary
   */
  @NotNull
  static SharedRouteSummary of(@NotNull SharedRouteLine line, @NotNull ShareCode code) {
    return new SharedRouteSummary(
        line.id(),
        line.name(),
        code.value(),
        line.title(),
        line.stops(),
        line.ships(),
        line.profit(),
        line.seconds(),
        line.profitPerHour(),
        line.cautiousProfit(),
        line.cautiousProfitPerHour(),
        line.sharedAt());
  }

  /**
   * Names the shared route without its name and code (REQ-TRADE-089).
   *
   * @return the id only
   */
  @Override
  public @NotNull String toString() {
    return "SharedRouteSummary[id=" + id + ", code=***]";
  }
}
