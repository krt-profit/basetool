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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A commodity terminal as {@link TradeCatalogueRepository#findTerminals()} reads it. */
interface TradeTerminalRow {

  /**
   * The terminal's id.
   *
   * @return the id
   */
  @NotNull
  UUID getId();

  /**
   * The live star system of its name.
   *
   * @return the system's id, or {@code null} when no live system carries the name
   */
  @Nullable
  UUID getStarSystemId();

  /**
   * The name of its star system.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getStarSystemName();

  /**
   * The name of the space station UEX puts it in.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getSpaceStationName();

  /**
   * The name of the city UEX puts it in.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getCityName();

  /**
   * The name of the outpost UEX puts it in.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getOutpostName();

  /**
   * Whether it loads ships itself.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getAutoLoad();

  /**
   * Whether it has a loading dock.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getLoadingDock();

  /**
   * Whether it has a freight elevator.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getFreightElevator();

  /**
   * Whether a ship can refuel there.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getRefuelling();

  /**
   * Returns the largest box the terminal handles.
   *
   * @return its size in SCU, or {@code null} when unknown
   */
  @Nullable
  Integer getMaxContainerSize();
}
