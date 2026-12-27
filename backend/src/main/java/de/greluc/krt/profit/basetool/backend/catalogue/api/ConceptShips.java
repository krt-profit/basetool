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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The concept-ship mark and the status of a ship type (REQ-P4K-081, ADR-0420): its sources say
 * whether it is a concept ship, and the administrator's {@link ConceptOverride} keeps or overrules
 * them. No member and no client writes the mark.
 *
 * <p>{@link ConceptShipJpql#CONCEPT_SHIP_TYPE_IDS} is the query form of {@link
 * #isConceptShip(ShipType)}.
 */
public final class ConceptShips {

  /** Non-instantiable static-helper holder. */
  private ConceptShips() {}

  /**
   * Whether the sources mark the ship type a concept ship: the applied loaner matrix revision lists
   * it as granting loaners and it holds no P4K GUID (REQ-HANGAR-032), or the applied pledge dataset
   * of p4kx lists it (REQ-P4K-087). The GUID guard keeps out a type that became flight ready while
   * its matrix row lingers, and the matrix's rows of game ships.
   *
   * @param shipType the ship type
   * @return the sources' verdict
   */
  public static boolean sourcesMark(@NotNull ShipType shipType) {
    return markOf(
        shipType.isLoanerMatrixGrants(),
        shipType.getP4kUuid() != null,
        shipType.isRsiPledgeListed());
  }

  /**
   * Returns the sources' verdict from its three facts.
   *
   * @param matrixGrants whether the loaner matrix lists the type as granting loaners
   * @param holdsGuid whether the type holds a P4K GUID
   * @param pledgeListed whether the pledge dataset lists the type
   * @return whether the sources mark the type a concept ship
   */
  public static boolean markOf(boolean matrixGrants, boolean holdsGuid, boolean pledgeListed) {
    return (matrixGrants && !holdsGuid) || pledgeListed;
  }

  /**
   * Whether the ship type is a concept ship.
   *
   * @param shipType the ship type
   * @return the override's resolution of the sources' verdict
   */
  public static boolean isConceptShip(@NotNull ShipType shipType) {
    return shipType.getConceptOverride().resolve(sourcesMark(shipType));
  }

  /**
   * Whether the ship type would be a concept ship if a loaner matrix revision other than the
   * applied one gave its share of the mark, as the dry run of a pending revision reads it
   * (REQ-HANGAR-037).
   *
   * @param shipType the ship type
   * @param matrixGrants whether that revision lists the type as granting loaners
   * @return the override's resolution of the sources' verdict under that revision
   */
  public static boolean isConceptShipUnder(@NotNull ShipType shipType, boolean matrixGrants) {
    return shipType
        .getConceptOverride()
        .resolve(markOf(matrixGrants, shipType.getP4kUuid() != null, shipType.isRsiPledgeListed()));
  }

  /**
   * Whether the ship type's override forces a verdict its sources do not give.
   *
   * @param shipType the ship type
   * @return {@code true} for an override other than {@link ConceptOverride#AUTOMATIC} that
   *     disagrees with the sources
   */
  public static boolean contradictsSources(@NotNull ShipType shipType) {
    return shipType.getConceptOverride().contradicts(sourcesMark(shipType));
  }

  /**
   * Returns the status of a ship type, the one function every surface reads.
   *
   * @param shipType the ship type
   * @return RSI's production stage of a concept ship the pledge dataset lists with one, {@link
   *     ShipTypeStatus#CONCEPT_SHIP} for another concept ship, else {@link
   *     ShipTypeStatus#NOT_IN_GAME} without a P4K GUID, else {@link ShipTypeStatus#FLIGHT_READY}
   */
  @NotNull
  public static ShipTypeStatus typeStatus(@NotNull ShipType shipType) {
    return status(
        isConceptShip(shipType),
        shipType.getP4kUuid() != null,
        shipType.isRsiPledgeListed(),
        shipType.getRsiProductionStatus());
  }

  /**
   * Returns the status the sources give a ship type, as if its override were {@link
   * ConceptOverride#AUTOMATIC}.
   *
   * @param shipType the ship type
   * @return the status of the sources' verdict
   */
  @NotNull
  public static ShipTypeStatus sourcesStatus(@NotNull ShipType shipType) {
    return sourcesStatus(
        shipType.isLoanerMatrixGrants(),
        shipType.getP4kUuid() != null,
        shipType.isRsiPledgeListed(),
        shipType.getRsiProductionStatus());
  }

  /**
   * Returns the status the sources give a ship type from its facts, for a caller that has not
   * written them.
   *
   * @param matrixGrants whether the loaner matrix lists the type as granting loaners
   * @param holdsGuid whether the type holds a P4K GUID
   * @param pledgeListed whether the pledge dataset lists the type
   * @param stage RSI's production stage, or {@code null}
   * @return the status of the sources' verdict
   */
  @NotNull
  public static ShipTypeStatus sourcesStatus(
      boolean matrixGrants,
      boolean holdsGuid,
      boolean pledgeListed,
      @Nullable RsiProductionStatus stage) {
    return status(markOf(matrixGrants, holdsGuid, pledgeListed), holdsGuid, pledgeListed, stage);
  }

  /**
   * Returns the status of a ship type under a concept verdict.
   *
   * @param conceptShip whether the type counts as a concept ship
   * @param holdsGuid whether the type holds a P4K GUID
   * @param pledgeListed whether the pledge dataset lists the type
   * @param stage RSI's production stage, or {@code null}
   * @return RSI's production stage or {@link ShipTypeStatus#CONCEPT_SHIP} for a concept ship, else
   *     {@link ShipTypeStatus#NOT_IN_GAME} without a P4K GUID, else {@link
   *     ShipTypeStatus#FLIGHT_READY}
   */
  @NotNull
  private static ShipTypeStatus status(
      boolean conceptShip,
      boolean holdsGuid,
      boolean pledgeListed,
      @Nullable RsiProductionStatus stage) {
    if (conceptShip) {
      return conceptStatus(pledgeListed, stage);
    }
    return holdsGuid ? ShipTypeStatus.FLIGHT_READY : ShipTypeStatus.NOT_IN_GAME;
  }

  /**
   * Returns the status of a concept ship: RSI's production stage while the pledge dataset lists it
   * with a known one.
   *
   * @param pledgeListed whether the pledge dataset lists the type
   * @param stage RSI's production stage, or {@code null}
   * @return {@link ShipTypeStatus#IN_CONCEPT}, {@link ShipTypeStatus#IN_PRODUCTION} or {@link
   *     ShipTypeStatus#CONCEPT_SHIP}
   */
  @NotNull
  public static ShipTypeStatus conceptStatus(
      boolean pledgeListed, @Nullable RsiProductionStatus stage) {
    return pledgeListed && stage != null ? stage.typeStatus() : ShipTypeStatus.CONCEPT_SHIP;
  }
}
