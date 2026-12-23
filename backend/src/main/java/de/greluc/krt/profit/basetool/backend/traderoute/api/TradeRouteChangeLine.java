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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What an edit did to one purchase and its sale.
 *
 * @param status what became of it
 * @param commodityId the commodity
 * @param commodityName its name
 * @param buyTerminalId where it is bought
 * @param buyTerminalName that terminal's name
 * @param sellTerminalId where it is sold
 * @param sellTerminalName that terminal's name
 * @param scuBefore how much all ships carried before
 * @param scuAfter how much they carry now
 * @param scuPerShipBefore how much each ship carried before
 * @param scuPerShipAfter how much each ship carries now
 */
public record TradeRouteChangeLine(
    @NotNull Status status,
    @NotNull UUID commodityId,
    @NotNull String commodityName,
    @NotNull UUID buyTerminalId,
    @NotNull String buyTerminalName,
    @NotNull UUID sellTerminalId,
    @NotNull String sellTerminalName,
    int scuBefore,
    int scuAfter,
    @NotNull @Unmodifiable List<Integer> scuPerShipBefore,
    @NotNull @Unmodifiable List<Integer> scuPerShipAfter) {

  /** Copies the lists. */
  public TradeRouteChangeLine {
    scuPerShipBefore = List.copyOf(scuPerShipBefore);
    scuPerShipAfter = List.copyOf(scuPerShipAfter);
  }

  /** What became of a purchase and its sale. */
  public enum Status {
    /** A re-planned route carries as much as before. */
    UNCHANGED,
    /** A re-planned route carries another amount. */
    CHANGED,
    /** A re-planned route found something better. */
    DROPPED,
    /** It can no longer be sold as it was planned. */
    NOT_SELLABLE_AS_PLANNED,
    /** Only the re-planned route has it. */
    NEW,
    /** A kept plan carries it in full. */
    KEPT,
    /** A kept plan has less room, cash, stock or demand for it. */
    REDUCED
  }
}
