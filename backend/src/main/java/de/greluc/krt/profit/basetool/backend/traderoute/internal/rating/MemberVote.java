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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One member's vote on one object (REQ-TRADE-124).
 *
 * @param value the mean of the member's reports by their weights
 * @param weight the weight of the newest report, whatever the number of reports
 * @param shares how the weight spreads over the reported values
 */
record MemberVote(double value, double weight, @NotNull @Unmodifiable Map<Integer, Double> shares) {

  /** Copies the shares. */
  MemberVote {
    shares = Map.copyOf(shares);
  }

  /**
   * Casts the vote.
   *
   * @param reports the member's counting reports on the object, at least one
   * @return the vote
   */
  @NotNull
  static MemberVote of(@NotNull List<RatingReport> reports) {
    double total = reports.stream().mapToDouble(RatingReport::weight).sum();
    double weight =
        reports.stream().max(Comparator.comparing(RatingReport::reportedAt)).orElseThrow().weight();
    double value =
        reports.stream().mapToDouble(report -> report.weight() * report.value()).sum() / total;
    Map<Integer, Double> shares = new TreeMap<>();
    reports.forEach(
        report -> shares.merge(report.value(), weight * report.weight() / total, Double::sum));
    return new MemberVote(value, weight, shares);
  }
}
