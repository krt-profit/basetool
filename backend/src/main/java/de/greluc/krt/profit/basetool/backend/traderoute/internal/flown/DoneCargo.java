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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/** Describes the ticked loading jobs of a flight as trades and lots of its route. */
final class DoneCargo {

  private final FlightState state;
  private final Map<LoadingJob.Key, LoadingJob> ticked;

  /**
   * Reads the ticked jobs.
   *
   * @param state the flight
   */
  DoneCargo(@NotNull FlightState state) {
    this.state = state;
    this.ticked =
        state.jobs().stream()
            .filter(LoadingJob::isTicked)
            .collect(Collectors.toMap(LoadingJob::key, Function.identity()));
  }

  boolean isTicked(@NotNull LoadingJob.Key key) {
    return ticked.containsKey(key);
  }

  /** Lists what was traded at a stop, with the actual quantities and the average actual price. */
  @NotNull
  List<TradeRouteTrade> tradesAt(int stop) {
    return state.route().stops().get(stop).trades().stream()
        .filter(trade -> isDoneAt(stop, trade.commodityId(), trade.side()))
        .map(trade ->
            trade.withAmounts(
                amountsAt(stop, trade.commodityId(), trade.side()),
                priceAt(stop, trade.commodityId(), trade.side())))
        .toList();
  }

  /** Adds what was traded at a stop to what is still planned there; the sales come first. */
  @NotNull
  List<TradeRouteTrade> tradesAt(int stop, @NotNull List<TradeRouteTrade> planned) {
    List<TradeRouteTrade> trades = new ArrayList<>();
    for (TradeRouteTrade done : tradesAt(stop)) {
      trades.add(
          planned.stream()
              .filter(done::isLike)
              .findFirst()
              .map(
                  more -> more.withAmounts(sum(done.scuPerShip(), more.scuPerShip()), more.price()))
              .orElse(done));
    }
    planned.stream().filter(more -> trades.stream().noneMatch(more::isLike)).forEach(trades::add);
    trades.sort(Comparator.comparing(trade -> trade.side() == TradeSide.PURCHASE));
    return trades;
  }

  /**
   * Pairs each sale with the oldest cargo of its ship, the ones still planned included.
   *
   * @param planned the lots of the rest at its landings, zero being the cargo aboard
   * @param offset what turns a landing of the rest into a stop of the route
   * @return the lots of the whole route in flying order; cargo without a sale is in none
   */
  @NotNull
  List<TradeRouteLot> lotsWith(@NotNull List<TradeRouteLot> planned, int offset) {
    LotBook book = new LotBook(state.ships().size());
    ticked.values().stream()
        .sorted(FlightLedger.FLYING_ORDER)
        .forEach(job -> {
          LoadingJob.Key key = job.key();
          if (key.side() == TradeSide.PURCHASE) {
            book.buy(key, job.scu(), priceAt(key.stop(), key.commodityId(), key.side()));
          } else {
            book.sell(key, job.scu(), priceAt(key.stop(), key.commodityId(), key.side()));
          }
        });
    planned.stream()
        .sorted(Comparator.comparingInt(TradeRouteLot::sellStop))
        .forEach(lot -> {
          int sellStop = lot.sellStop() + offset;
          for (int ship = 0; ship < lot.scuPerShip().size(); ship++) {
            int scu = lot.scuPerShip().get(ship);
            LoadingJob.Key sale =
                new LoadingJob.Key(sellStop, ship, lot.commodityId(), TradeSide.SALE);
            if (lot.buyStop() == 0) {
              book.sell(sale, scu, lot.salePrice());
            } else if (scu > 0) {
              book.carry(lot.buyStop() + offset, sale, scu, lot.purchasePrice(), lot.salePrice());
            }
          }
        });
    return book.lots();
  }

  private boolean isDoneAt(int stop, @NotNull UUID commodity, @NotNull TradeSide side) {
    return IntStream.range(0, state.ships().size())
        .anyMatch(ship -> isTicked(new LoadingJob.Key(stop, ship, commodity, side)));
  }

  @NotNull
  private List<Integer> amountsAt(int stop, @NotNull UUID commodity, @NotNull TradeSide side) {
    return IntStream.range(0, state.ships().size())
        .mapToObj(ship -> ticked.get(new LoadingJob.Key(stop, ship, commodity, side)))
        .map(job -> job == null ? 0 : job.scu())
        .toList();
  }

  /** Averages the actual prices of the ships by what each traded. */
  @NotNull
  private BigDecimal priceAt(int stop, @NotNull UUID commodity, @NotNull TradeSide side) {
    List<LoadingJob> jobs =
        ticked.values().stream()
            .filter(job ->
                job.key().stop() == stop
                    && job.key().commodityId().equals(commodity)
                    && job.key().side() == side)
            .toList();
    long scu = jobs.stream().mapToLong(LoadingJob::scu).sum();
    return RouteDescriber.money(
        scu == 0
            ? jobs.getFirst().price()
            : jobs.stream().mapToLong(job -> job.scu() * job.price()).sum() / scu);
  }

  @NotNull
  private static List<Integer> sum(@NotNull List<Integer> some, @NotNull List<Integer> others) {
    return IntStream.range(0, some.size())
        .mapToObj(ship -> some.get(ship) + others.get(ship))
        .toList();
  }

  /** Collects lots while the ships buy and sell in flying order. */
  private static final class LotBook {

    private final int ships;
    private final Map<Hold, Deque<Batch>> aboard = new HashMap<>();
    private final Map<Way, Amounts> lots = new TreeMap<>(Way.FLYING_ORDER);

    LotBook(int ships) {
      this.ships = ships;
    }

    void buy(@NotNull LoadingJob.Key key, int scu, @NotNull BigDecimal price) {
      aboard
          .computeIfAbsent(new Hold(key.ship(), key.commodityId()), _ -> new ArrayDeque<>())
          .add(new Batch(key.stop(), scu, price));
    }

    void sell(@NotNull LoadingJob.Key key, int scu, @NotNull BigDecimal price) {
      Deque<Batch> batches =
          aboard.getOrDefault(new Hold(key.ship(), key.commodityId()), new ArrayDeque<>());
      int left = scu;
      while (left > 0 && !batches.isEmpty()) {
        Batch oldest = batches.removeFirst();
        int sold = Math.min(left, oldest.scu());
        if (sold > 0) {
          carry(oldest.stop(), key, sold, oldest.price(), price);
        }
        if (sold < oldest.scu()) {
          batches.addFirst(new Batch(oldest.stop(), oldest.scu() - sold, oldest.price()));
        }
        left -= sold;
      }
    }

    void carry(
        int buyStop,
        @NotNull LoadingJob.Key sale,
        int scu,
        @NotNull BigDecimal purchasePrice,
        @NotNull BigDecimal salePrice) {
      Amounts amounts =
          lots.computeIfAbsent(
              new Way(buyStop, sale.stop(), sale.commodityId()), _ -> new Amounts(ships));
      amounts.scuPerShip[sale.ship()] += scu;
      amounts.purchasePrice = purchasePrice;
      amounts.salePrice = salePrice;
    }

    @NotNull
    List<TradeRouteLot> lots() {
      return lots.entrySet().stream()
          .map(lot ->
              new TradeRouteLot(
                  lot.getKey().commodityId(),
                  lot.getKey().buyStop(),
                  lot.getKey().sellStop(),
                  Arrays.stream(lot.getValue().scuPerShip).boxed().toList(),
                  lot.getValue().purchasePrice,
                  lot.getValue().salePrice))
          .toList();
    }
  }

  /** One commodity in one ship. */
  private record Hold(int ship, @NotNull UUID commodityId) {}

  /** What a ship bought at one stop. */
  private record Batch(int stop, int scu, @NotNull BigDecimal price) {}

  /** From where to where a commodity goes. */
  private record Way(int buyStop, int sellStop, @NotNull UUID commodityId) {

    private static final Comparator<Way> FLYING_ORDER =
        Comparator.comparingInt(Way::buyStop)
            .thenComparingInt(Way::sellStop)
            .thenComparing(Way::commodityId);
  }

  /** What the ships carry one way. */
  private static final class Amounts {

    private final int[] scuPerShip;
    private BigDecimal purchasePrice = BigDecimal.ZERO;
    private BigDecimal salePrice = BigDecimal.ZERO;

    Amounts(int ships) {
      this.scuPerShip = new int[ships];
    }
  }
}
