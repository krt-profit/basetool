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

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapObjectReassignmentParticipant;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets the reports about a place follow the object of the game they rate (REQ-P4K-117). An import
 * moves a place only to an object it adds itself, which nobody has rated (REQ-P4K-116).
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class StopRatingPlaceReassignment implements StarmapObjectReassignmentParticipant {

  private final StopRatingRepository reports;
  private final Clock clock;

  /**
   * Deletes the reports about every named object and stores them again in the order they were made,
   * because the unique constraint would refuse two objects that trade their reports row by row.
   *
   * @param targets the new id of each id
   */
  @Override
  public void reassignStarmapObjects(@NotNull Map<UUID, UUID> targets) {
    Set<UUID> places = new HashSet<>(targets.keySet());
    places.addAll(targets.values());
    Instant lastFullHour = RatingLife.lastFullHour(clock.instant());
    List<StopRating> affected = reports.findByPlaceIdInOrderByReportedAtAscIdAsc(places);
    reports.deleteAllByIdInBatch(affected.stream().map(StopRating::getId).toList());
    for (StopRating report : affected) {
      UUID place = report.getPlaceId();
      reports.report(
          UUID.randomUUID(),
          report.getUserId(),
          report.getScale().name(),
          targets.getOrDefault(place, place),
          null,
          null,
          null,
          report.getRating(),
          report.getReportedAt(),
          report.getReportDay(),
          report.getOrigin(),
          report.getCountedRating() == null ? null : report.getCountedRating().intValue(),
          report.getCountedAt(),
          lastFullHour);
    }
  }
}
