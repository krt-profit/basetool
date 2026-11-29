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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Objects;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The rules which ship types the pickers offer and which a member may hold, and the guards every
 * write runs on the ship type it sets (REQ-P4K-080): a mission or template write accepts only a
 * ship type the game files list, neither hidden nor retired nor a concept ship; a hangar write also
 * accepts a concept ship that is not hidden. A write that keeps an entry's current ship type passes
 * whatever that type has become.
 *
 * <p>{@link OfferedShipTypeJpql#OFFERED_SHIP} and {@link OfferedShipTypeJpql#HOLDABLE_SHIP} are the
 * query forms of {@link #isOffered(ShipType)} and {@link #isHoldable(ShipType)}.
 */
public final class OfferedShipTypes {

  /** Non-instantiable static-helper holder. */
  private OfferedShipTypes() {}

  /**
   * Whether the pickers offer the ship type.
   *
   * @param shipType the ship type
   * @return {@code true} when the P4K matched it, it is neither hidden nor retired and it is no
   *     concept ship (REQ-P4K-081)
   */
  public static boolean isOffered(@NotNull ShipType shipType) {
    return !shipType.isHidden()
        && shipType.getP4kUuid() != null
        && !shipType.isP4kRetired()
        && !ConceptShips.isConceptShip(shipType);
  }

  /**
   * Whether a member may hold a ship of the type (REQ-P4K-080, REQ-P4K-081).
   *
   * @param shipType the ship type
   * @return {@code true} when the pickers offer it, or when it is a concept ship that is not hidden
   */
  public static boolean isHoldable(@NotNull ShipType shipType) {
    return isOffered(shipType) || (ConceptShips.isConceptShip(shipType) && !shipType.isHidden());
  }

  /**
   * Whether the ship type is one the game files do not list: the P4K never matched it.
   *
   * @param shipType the ship type
   * @return {@code true} when it holds no P4K GUID
   */
  public static boolean isNotInGame(@NotNull ShipType shipType) {
    return shipType.getP4kUuid() == null;
  }

  /**
   * Returns the ship type when the pickers offer it.
   *
   * @param shipType the ship type a write sets
   * @return {@code shipType}
   * @throws ShipTypeNotOfferedException when it is hidden, retired, unknown to the game files or a
   *     concept ship
   */
  @Contract("_ -> param1")
  public static @NotNull ShipType requireOffered(@NotNull ShipType shipType) {
    if (!isOffered(shipType)) {
      throw new ShipTypeNotOfferedException();
    }
    return shipType;
  }

  /**
   * Returns the ship type an update sets when it is the entry's current ship type or one the
   * pickers offer, so an entry of a type that has left the pickers stays editable as long as it
   * keeps that type.
   *
   * @param requested the ship type the update sets
   * @param current the entry's ship type before the update, or {@code null} when it has none
   * @return {@code requested}
   * @throws ShipTypeNotOfferedException when the type changes to one the pickers do not offer
   */
  @Contract("_, _ -> param1")
  public static @NotNull ShipType requireOfferedOrCurrent(
      @NotNull ShipType requested, @Nullable ShipType current) {
    return isCurrent(requested, current) ? requested : requireOffered(requested);
  }

  /**
   * Returns the ship type a hangar write sets when a member may hold it.
   *
   * @param shipType the ship type a hangar write sets
   * @return {@code shipType}
   * @throws ShipTypeNotOfferedException when it is neither offered nor a concept ship that is not
   *     hidden
   */
  @Contract("_ -> param1")
  public static @NotNull ShipType requireHoldable(@NotNull ShipType shipType) {
    if (!isHoldable(shipType)) {
      throw new ShipTypeNotOfferedException();
    }
    return shipType;
  }

  /**
   * Returns the ship type a hangar update sets when it is the ship's current type or one a member
   * may hold, so a ship of a type no member may hold any more stays editable while it keeps it.
   *
   * @param requested the ship type the update sets
   * @param current the ship's type before the update, or {@code null} when it has none
   * @return {@code requested}
   * @throws ShipTypeNotOfferedException when the type changes to one no member may hold
   */
  @Contract("_, _ -> param1")
  public static @NotNull ShipType requireHoldableOrCurrent(
      @NotNull ShipType requested, @Nullable ShipType current) {
    return isCurrent(requested, current) ? requested : requireHoldable(requested);
  }

  /**
   * Whether an update keeps the entry's ship type.
   *
   * @param requested the ship type the update sets
   * @param current the entry's ship type before the update, or {@code null} when it has none
   * @return {@code true} when both name the same row
   */
  private static boolean isCurrent(@NotNull ShipType requested, @Nullable ShipType current) {
    return current != null && Objects.equals(requested.getId(), current.getId());
  }
}
