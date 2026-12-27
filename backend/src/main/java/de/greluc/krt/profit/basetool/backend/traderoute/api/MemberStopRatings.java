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

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The stop ratings of all members and one member's own reports (REQ-TRADE-115 to 128). */
public interface MemberStopRatings {

  /**
   * Shows what the members' reports add up to.
   *
   * @return every aggregate of the current data version
   */
  @NotNull
  StopRatingAggregates aggregates();

  /**
   * Lists a member's own counting reports.
   *
   * @param memberId the member
   * @return the reports, the newest first
   */
  @NotNull
  @Unmodifiable
  List<OwnStopRating> own(@NotNull UUID memberId);

  /**
   * Stores a member's report. A second one on the same object and UTC day replaces the first.
   *
   * @param memberId the member
   * @param clientId the exchange client it came through, stored as its origin
   * @param request what the member observed
   * @return the stored report
   * @throws jakarta.validation.ConstraintViolationException when the report is malformed
   * @throws TradeRouteProblemException when the place, terminal or commodity is unknown
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the terminal does
   *     not trade the commodity on that side
   * @throws de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException when the
   *     member's reports of the hour are used up
   */
  @NotNull
  OwnStopRating report(
      @NotNull UUID memberId, @NotNull String clientId, @NotNull @Valid StopRatingRequest request);

  /**
   * Deletes one of a member's reports.
   *
   * @param memberId the member
   * @param reportId the report
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has no
   *     such report
   */
  void delete(@NotNull UUID memberId, @NotNull UUID reportId);
}
