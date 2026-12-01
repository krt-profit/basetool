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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedLocations;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Decides whether an undo may put a ship or a loaner back on a place (REQ-XCH-022, REQ-P4K-039).
 */
@Component
@RequiredArgsConstructor
class ExchangeRestorablePlaces {

  private final LocationRepository locationRepository;

  /**
   * Whether an undo may put a hangar entry back on a place: the place still exists and is the
   * entry's current one or one the pickers offer.
   *
   * @param locationId the place the earlier state names
   * @param current the ship or loaner as it is now, or {@code null} when it is gone
   * @return {@code true} when the hangar would accept the place
   */
  boolean allows(@NotNull UUID locationId, @Nullable Ship current) {
    if (current != null
        && current.getLocation() != null
        && locationId.equals(current.getLocation().getId())) {
      return true;
    }
    return locationRepository.findById(locationId).filter(OfferedLocations::isOffered).isPresent();
  }
}
