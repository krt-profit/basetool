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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One purchase or sale of one commodity by one ship at one stop (REQ-TRADE-139). Prices are
 * hundredths of an aUEC per SCU.
 *
 * @param key which trade it is
 * @param plannedScu the planned quantity
 * @param plannedPrice the planned price
 * @param actual what was traded, or {@code null} while the job is not ticked
 */
public record FlownTrade(
    @NotNull Key key, int plannedScu, @With long plannedPrice, @Nullable Actual actual) {

  /**
   * Tells whether the job is done.
   *
   * @return {@code true} once it is ticked
   */
  public boolean isTicked() {
    return actual != null;
  }

  /**
   * Tells whether something else was traded than planned.
   *
   * @return {@code true} for a ticked job of another quantity or price
   */
  public boolean isDeviating() {
    return actual != null && !actual.equals(new Actual(plannedScu, plannedPrice));
  }

  /** Returns the actual quantity, else the planned one. */
  int scu() {
    return actual == null ? plannedScu : actual.scu();
  }

  /** Returns the actual price, else the planned one. */
  long price() {
    return actual == null ? plannedPrice : actual.price();
  }

  /**
   * Which trade a job is.
   *
   * @param stop the stop's position, counted from zero
   * @param ship the ship's number
   * @param commodityId the commodity
   * @param side whether it is bought or sold
   */
  public record Key(int stop, int ship, @NotNull UUID commodityId, @NotNull TradeSide side) {}

  /**
   * What was traded.
   *
   * @param scu the quantity
   * @param price the price
   */
  public record Actual(int scu, long price) {}
}
