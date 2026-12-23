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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * Books whole SCU of trade paths for several ships and knows what still fits: every ship's hold and
 * cash, and the stock and demand the ships share.
 *
 * <p>A path takes its cost out of the ship's cash from its buying stop up to its selling stop and
 * adds its margin from there on, so only the stops in between limit it.
 */
final class CargoLedger {

  private final List<TradePath> paths;

  /** Free SCU by ship and leg. */
  private final int[][] free;

  /** Cash by ship and stop after the stop's purchases, or an empty row for unlimited cash. */
  private final long[][] cash;

  private final Map<TradePath.Side, Integer> stockLeft = new HashMap<>();
  private final Map<TradePath.Side, Integer> demandLeft = new HashMap<>();
  private final int[][] booked;

  /**
   * Opens a ledger without a booking.
   *
   * @param paths the paths
   * @param stops how many stops the route has
   * @param holds the ships
   */
  CargoLedger(@NotNull List<TradePath> paths, int stops, @NotNull List<CargoHold> holds) {
    this.paths = paths;
    free = new int[holds.size()][stops - 1];
    cash = new long[holds.size()][];
    booked = new int[holds.size()][paths.size()];
    for (int ship = 0; ship < holds.size(); ship++) {
      CargoHold hold = holds.get(ship);
      Arrays.fill(free[ship], hold.scu());
      cash[ship] = new long[hold.capital() == null ? 0 : stops];
      if (hold.capital() != null) {
        Arrays.fill(cash[ship], hold.capital());
      }
    }
    for (TradePath path : paths) {
      stockLeft.put(path.purchase(), path.stock());
      demandLeft.put(path.sale(), path.demand());
    }
  }

  /**
   * Books as much of a path as fits.
   *
   * @param ship the ship that carries it
   * @param index the path's index
   * @param scu the most to book
   * @return the SCU booked
   */
  int book(int ship, int index, int scu) {
    TradePath path = paths.get(index);
    int units = Math.min(scu, room(ship, path));
    if (units <= 0) {
      return 0;
    }
    for (int leg = path.buyStop(); leg < path.sellStop(); leg++) {
      free[ship][leg] -= units;
    }
    for (int stop = path.buyStop(); stop < cash[ship].length; stop++) {
      cash[ship][stop] += units * (stop < path.sellStop() ? -path.purchasePrice() : path.margin());
    }
    stockLeft.merge(path.purchase(), -units, Integer::sum);
    demandLeft.merge(path.sale(), -units, Integer::sum);
    booked[ship][index] += units;
    return units;
  }

  private int room(int ship, @NotNull TradePath path) {
    int room =
        Math.min(
            stockLeft.getOrDefault(path.purchase(), 0), demandLeft.getOrDefault(path.sale(), 0));
    for (int leg = path.buyStop(); leg < path.sellStop(); leg++) {
      room = Math.min(room, free[ship][leg]);
    }
    if (cash[ship].length > 0 && path.purchasePrice() > 0) {
      for (int stop = path.buyStop(); stop < path.sellStop(); stop++) {
        room = (int) Math.min(room, cash[ship][stop] / path.purchasePrice());
      }
    }
    return room;
  }

  /**
   * Returns what is booked for a ship.
   *
   * @param ship the ship
   * @return its plan
   */
  @NotNull
  CargoPlan planOf(int ship) {
    return new CargoPlan(
        IntStream.range(0, paths.size())
            .filter(index -> booked[ship][index] > 0)
            .mapToObj(index -> paths.get(index).lot(booked[ship][index]))
            .toList());
  }
}
