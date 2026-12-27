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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * The place of a port in a loadout tree: the place among its siblings of every port from the top
 * level down to it.
 *
 * @param ordinals the places, each from 0; never empty
 */
public record P4kPortPath(@NotNull List<Integer> ordinals) {

  /**
   * Copies the places.
   *
   * @param ordinals the places
   */
  public P4kPortPath {
    ordinals = List.copyOf(ordinals);
  }
}
