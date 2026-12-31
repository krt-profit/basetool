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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.Set;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The hold and the cash one ship trades with.
 *
 * @param scu the SCU it carries at most
 * @param capital the cash it starts with in hundredths of an aUEC, or {@code null} for unlimited
 * @param closed the trades it must not take
 * @param maxDistinctCommodities the per-leg commodity limit, zero for unlimited
 * @param retained commodity IDs that remain aboard without a planned sale
 */
@With
public record CargoHold(
    int scu,
    @Nullable Long capital,
    @NotNull @Unmodifiable Set<ClosedTrade> closed,
    int maxDistinctCommodities,
    @NotNull @Unmodifiable Set<Integer> retained) {

  /** Copies the closed trades and the retained cargo. */
  public CargoHold {
    closed = Set.copyOf(closed);
    retained = Set.copyOf(retained);
  }

  /**
   * Creates a hold with no limit on distinct commodities.
   *
   * @param scu capacity in SCU
   * @param capital initial cash in hundredths of an aUEC, or null for unlimited
   * @param closed trades already settled
   */
  public CargoHold(int scu, @Nullable Long capital, @NotNull Set<ClosedTrade> closed) {
    this(scu, capital, closed, 0, Set.of());
  }

  /**
   * Creates a hold that may take every trade.
   *
   * @param scu the SCU it carries at most
   * @param capital the cash it starts with in hundredths of an aUEC, or {@code null} for unlimited
   */
  public CargoHold(int scu, @Nullable Long capital) {
    this(scu, capital, Set.of());
  }

  /**
   * Whether the ship can pay for a plan.
   *
   * @param plan the plan
   * @return {@code false} when some purchase needs more cash than the ship has by then
   */
  public boolean pays(@NotNull CargoPlan plan) {
    return capital == null || plan.peakOutlay() <= capital;
  }

  /**
   * Checks the commodity limit independently on every leg.
   *
   * @param plan purchases and sales in this hold
   * @return whether the cargo can travel together
   */
  public boolean fits(@NotNull CargoPlan plan) {
    return CargoKinds.fits(this, plan);
  }

  /** Returns the most the ship may take of a path, whatever else it carries. */
  int mostOf(@NotNull TradePath path) {
    boolean open =
        closed.isEmpty()
            || (!closed.contains(
                    new ClosedTrade(path.commodity(), path.buyStop(), TradeSide.PURCHASE))
                && !closed.contains(
                    new ClosedTrade(path.commodity(), path.sellStop(), TradeSide.SALE)));
    return open ? scu : 0;
  }

  /**
   * One side of a commodity at a stop.
   *
   * @param commodity the commodity's number
   * @param stop the stop, counted from zero in flying order
   * @param side whether it is bought or sold there
   */
  public record ClosedTrade(int commodity, int stop, @NotNull TradeSide side) {}
}
