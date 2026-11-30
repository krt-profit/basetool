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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.Objects;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The rules a create and an edit apply to a ship's origin (REQ-HANGAR-017): a ship of a concept
 * type is always {@code PLEDGE}, without the import lock, so its origin is editable again once the
 * type is flight ready (ADR-0418). {@code LOANER} is the system's alone: no write sets it, and a
 * loaner never leaves it (REQ-HANGAR-035).
 */
final class ShipOriginRules {

  private ShipOriginRules() {}

  /**
   * Returns the origin a create stores for a ship of the given type.
   *
   * @param shipType the ship's type
   * @param requested the create's origin, or {@code null} when it names none
   * @return {@code PLEDGE} for a concept type, else the requested origin or {@code UNKNOWN}
   * @throws BadRequestException when the create names {@code LOANER}, or a concept type's ship
   *     another origin than {@code PLEDGE}
   */
  static @NotNull ShipOrigin forCreate(@NotNull ShipType shipType, @Nullable ShipOrigin requested) {
    refuseLoaner(requested);
    if (ConceptShips.isConceptShip(shipType)) {
      return requirePledge(requested);
    }
    return Objects.requireNonNullElse(requested, ShipOrigin.UNKNOWN);
  }

  /**
   * Refuses a create from the web form that names neither {@code PLEDGE} nor {@code IN_GAME}.
   *
   * @param origin the requested origin
   * @return the origin, now known to be a choice
   * @throws BadRequestException when it is absent or {@code UNKNOWN}
   */
  @Contract("null -> fail")
  static @NotNull ShipOrigin requireChoice(@Nullable ShipOrigin origin) {
    if (origin == null || !origin.isChoice()) {
      throw new BadRequestException("Choose whether the ship was pledged or bought in-game");
    }
    return origin;
  }

  /**
   * Sets an edit's origin on a ship that takes the given type: a concept type sets {@code PLEDGE};
   * otherwise an absent origin, or the one the ship already reads as, changes nothing.
   *
   * @param ship the ship to change
   * @param shipType the type the ship has after the edit
   * @param requested the edit's origin, or {@code null} to keep it
   * @return {@code true} when the stored origin changed; never for a loaner
   * @throws BadRequestException when the edit names {@code LOANER}, names any origin for a loaner,
   *     or a concept type's ship or a locked ship names another origin than {@code PLEDGE}
   */
  static boolean apply(
      @NotNull Ship ship, @NotNull ShipType shipType, @Nullable ShipOrigin requested) {
    refuseLoaner(requested);
    if (ship.isLoaner()) {
      if (requested != null) {
        throw new BadRequestException("A loaner keeps its origin");
      }
      return false;
    }
    ShipOrigin target = ConceptShips.isConceptShip(shipType) ? requirePledge(requested) : requested;
    if (target == null || target == ship.effectiveOrigin()) {
      return false;
    }
    if (ship.isOriginLocked()) {
      throw new BadRequestException("An import fixed this ship's origin to PLEDGE");
    }
    ship.setOrigin(target);
    return true;
  }

  /**
   * Refuses another origin than {@code PLEDGE} for a ship of a concept type.
   *
   * @param requested the requested origin, or {@code null} when none is named
   * @return {@code PLEDGE}
   * @throws BadRequestException when another origin is named
   */
  private static @NotNull ShipOrigin requirePledge(@Nullable ShipOrigin requested) {
    if (requested != null && requested != ShipOrigin.PLEDGE) {
      throw new BadRequestException("A concept ship is always pledged");
    }
    return ShipOrigin.PLEDGE;
  }

  /**
   * Refuses a write that names {@code LOANER}, which only the reconciler sets.
   *
   * @param requested the requested origin, or {@code null} when none is named
   * @throws BadRequestException when it is {@code LOANER}
   */
  private static void refuseLoaner(@Nullable ShipOrigin requested) {
    if (requested == ShipOrigin.LOANER) {
      throw new BadRequestException("Only the system keeps loaners");
    }
  }
}
