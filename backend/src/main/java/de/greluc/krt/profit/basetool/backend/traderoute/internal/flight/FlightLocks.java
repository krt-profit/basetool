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
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes everything a write to a member's flight, or to a loading job the member ticked, locks. A
 * merge or an account deletion takes it before the account rows, which the start and the end of a
 * flight reference after their own locks (REQ-SEC-046).
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class FlightLocks {

  private final FlightRepository flights;

  /**
   * Locks the flights of some members and the mission flights they ticked, and keeps new ones from
   * starting until the transaction ends.
   *
   * @param members the members
   */
  void forMembers(@NotNull UUID... members) {
    List<UUID> ordered = Stream.of(members).distinct().sorted().toList();
    ordered.forEach(flights::lockStart);
    ordered.forEach(flights::lockByUserId);
    flights.lockTickedBy(ordered);
  }
}
