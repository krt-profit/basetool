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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** The edit steps of the running flights and the routes before their deviating ticks. */
interface EarlierPlanRepository extends JpaRepository<EarlierPlan, UUID> {

  /**
   * Lists the edit steps of a flight.
   *
   * @param flightId the flight
   * @return the steps, the first one first
   */
  List<EarlierPlan> findByFlightIdAndEditStepNotNullOrderByEditStep(UUID flightId);

  /**
   * Finds the route a tick replaced.
   *
   * @param loadingId the loading job
   * @return the route, or nothing when the tick replaced none
   */
  Optional<EarlierPlan> findByLoadingId(UUID loadingId);
}
