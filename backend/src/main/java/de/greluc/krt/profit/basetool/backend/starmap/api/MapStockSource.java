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

package de.greluc.krt.profit.basetool.backend.starmap.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Pageable;

/**
 * A module's stock at the places of the starmap (ADR-0481). It answers for the current caller and
 * from the scoped query of its own page, so the map never decides a right itself (REQ-MAP-020).
 */
public interface MapStockSource {

  /**
   * Names the section it fills.
   *
   * @return the section, which no other source fills
   */
  @NotNull
  MapStockSection section();

  /**
   * Reads what the caller finds at a place on the source's page.
   *
   * @param placeId the starmap object, whose id its storage place shares
   * @param page the page, without a sort; the source orders its rows
   * @return the rows, or {@link MapStockPage#EMPTY} when there are none for the caller
   */
  @NotNull
  MapStockPage read(@NotNull UUID placeId, @NotNull Pageable page);
}
