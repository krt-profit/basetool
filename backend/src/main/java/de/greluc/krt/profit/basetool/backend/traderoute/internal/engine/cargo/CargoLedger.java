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
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Books whole SCU of trade paths for several ships and knows what still fits: every ship's hold and
 * cash, and the stock and demand the ships share.
 *
 * <p>A path takes its cost out of the ship's cash from its buying stop up to its selling stop and
 * adds its margin from there on, so only the stops in between limit it.
 */
final class CargoLedger {

  private final CargoChoice choice;
  private final List<TradePath> paths;

  /** Free SCU by ship and leg. */
  private final int[][] free;

  /** Cash by ship and stop after the stop's purchases, or an empty row for unlimited cash. */
  private final long[][] cash;

  private final Map<TradePath.Side, Integer> stockLeft = new HashMap<>();
  private final Map<TradePath.Side, Integer> demandLeft = new HashMap<>();
  private final int[][] booked;
  private final CargoKinds[] kinds;

  /**
   * Opens a ledger with what is settled already.
   *
   * @param choice the ships and the paths
   */
  CargoLedger(@NotNull CargoChoice choice) {
    this.choice = choice;
    this.paths = choice.paths();
    int ships = choice.holds().size();
    free = new int[ships][choice.stops() - 1];
    cash = new long[ships][];
    booked = new int[ships][paths.size()];
    kinds = new CargoKinds[ships];
    for (TradePath path : paths) {
      stockLeft.put(path.purchase(), path.stock());
      demandLeft.put(path.sale(), path.demand());
    }
    for (int ship = 0; ship < ships; ship++) {
      CargoHold hold = choice.holds().get(ship);
      Arrays.fill(free[ship], hold.scu());
      kinds[ship] = new CargoKinds(hold, choice.stops() - 1);
      cash[ship] = new long[hold.capital() == null ? 0 : choice.stops()];
      if (hold.capital() != null) {
        Arrays.fill(cash[ship], hold.capital());
      }
      for (CargoLot lot : choice.settled().get(ship).lots()) {
        kinds[ship].load(lot.commodity(), lot.buyStop(), lot.sellStop());
        move(ship, lot.buyStop(), lot.sellStop(), lot.scu(), lot.purchasePrice(), lot.salePrice());
        stockLeft.computeIfPresent(TradePath.purchaseOf(lot), (_, left) -> left - lot.scu());
        demandLeft.computeIfPresent(TradePath.saleOf(lot), (_, left) -> left - lot.scu());
      }
    }
  }

  /** Takes cargo aboard for some legs and settles what it costs and brings in. */
  private void move(
      int ship, int buyStop, int sellStop, int scu, long purchasePrice, long salePrice) {
    for (int leg = buyStop; leg < sellStop; leg++) {
      free[ship][leg] -= scu;
    }
    for (int stop = buyStop; stop < cash[ship].length; stop++) {
      cash[ship][stop] += scu * (stop < sellStop ? -purchasePrice : salePrice - purchasePrice);
    }
  }

  /** Returns the SCU a ship has free on the leg that starts at a stop. */
  int freeScu(int ship, int stop) {
    return Math.max(0, free[ship][stop]);
  }

  /** Returns the cash a ship with limited cash has after the purchases of a stop. */
  long cashAfter(int ship, int stop) {
    return Math.max(0, cash[ship][stop]);
  }

  /** Returns how much of a path's stock is left for all ships. */
  int stockLeft(@NotNull TradePath path) {
    return Math.max(0, stockLeft.getOrDefault(path.purchase(), 0));
  }

  /** Returns how much of a path's demand is left for all ships. */
  int demandLeft(@NotNull TradePath path) {
    return Math.max(0, demandLeft.getOrDefault(path.sale(), 0));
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
    // Existing cargo is mandatory; its sales are booked before any new purchase.
    if (scu <= 0
        || (index >= choice.firstOpenPath()
            && !kinds[ship].allows(path.commodity(), path.buyStop(), path.sellStop()))) {
      return 0;
    }
    int units =
        Math.min(
            Math.min(scu, choice.most().get(ship).get(index) - booked[ship][index]),
            room(ship, path));
    if (units <= 0) {
      return 0;
    }
    move(ship, path.buyStop(), path.sellStop(), units, path.purchasePrice(), path.salePrice());
    kinds[ship].load(path.commodity(), path.buyStop(), path.sellStop());
    stockLeft.merge(path.purchase(), -units, Integer::sum);
    demandLeft.merge(path.sale(), -units, Integer::sum);
    booked[ship][index] += units;
    return units;
  }

  @NotNull
  CargoKinds kinds(int ship) {
    return kinds[ship];
  }

  private int room(int ship, @NotNull TradePath path) {
    int room = Math.min(stockLeft(path), demandLeft(path));
    for (int leg = path.buyStop(); leg < path.sellStop(); leg++) {
      room = Math.min(room, free[ship][leg]);
    }
    if (cash[ship].length > 0 && path.purchasePrice() > 0) {
      for (int stop = path.buyStop(); stop < path.sellStop(); stop++) {
        room = (int) Math.min(room, cashAfter(ship, stop) / path.purchasePrice());
      }
    }
    for (int stop = path.sellStop(); path.margin() < 0 && stop < cash[ship].length; stop++) {
      room = (int) Math.min(room, cashAfter(ship, stop) / -path.margin());
    }
    return room;
  }

  /**
   * Books a path for all ships together, each as close to its share by capacity as it can. Without
   * any hold nothing is booked.
   *
   * @param index the path's index
   * @param scu the most to book
   * @return the SCU booked
   */
  int bookForAll(int index, int scu) {
    long capacity = choice.holds().stream().mapToLong(CargoHold::scu).sum();
    if (capacity == 0) {
      return 0;
    }
    int left = scu;
    for (int ship = 0; ship < booked.length; ship++) {
      left -= book(ship, index, (int) ((long) scu * choice.holds().get(ship).scu() / capacity));
    }
    for (int ship = 0; ship < booked.length; ship++) {
      left -= book(ship, index, left);
    }
    return scu - left;
  }

  /**
   * Returns what is settled and booked for a ship.
   *
   * @param ship the ship
   * @return its plan
   */
  @NotNull
  CargoPlan planOf(int ship) {
    return new CargoPlan(
        Stream.concat(
                choice.settled().get(ship).lots().stream(),
                IntStream.range(0, paths.size())
                    .filter(index -> booked[ship][index] > 0)
                    .mapToObj(index -> paths.get(index).lot(booked[ship][index])))
            .toList());
  }
}
