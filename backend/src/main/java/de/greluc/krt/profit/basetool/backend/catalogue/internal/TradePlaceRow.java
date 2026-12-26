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

/**
 * A space station, city, outpost or point of interest as {@link
 * TradeCatalogueRepository#findPlaces()} reads it.
 */
interface TradePlaceRow {

  /**
   * The table the row comes from.
   *
   * @return one of the four place kinds
   */
  @NotNull
  StarmapPlaceKind getKind();

  /**
   * The starmap object it links to.
   *
   * @return the object's id, or {@code null} without a link
   */
  @Nullable
  UUID getStarmapObjectId();

  /**
   * The name of its star system.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getStarSystemName();

  /**
   * Its UEX name.
   *
   * @return the name, or {@code null}
   */
  @Nullable
  String getName();

  /**
   * Whether it is an armistice zone.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getArmistice();

  /**
   * Whether it is monitored.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getMonitored();

  /**
   * Whether a ship can refuel there.
   *
   * @return the flag, or {@code null} when UEX states none
   */
  @Nullable
  Boolean getRefuelling();
}
