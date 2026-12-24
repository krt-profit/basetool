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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Some values of the calculator under one heading.
 *
 * @param key the group's part of the message key {@code loadout.values.<key>}
 * @param lines its values
 */
public record ValueGroup(@NotNull String key, @NotNull @Unmodifiable List<ValueLine> lines) {

  /**
   * Copies the values.
   *
   * @param key the group's part of the message key
   * @param lines its values
   */
  public ValueGroup {
    lines = List.copyOf(lines);
  }

  /**
   * Lists the assumptions its values rest on, so the page states each one once.
   *
   * @return the assumptions in the order they appear
   */
  public @NotNull @Unmodifiable List<ValueAssumption> assumptions() {
    return lines.stream().flatMap(line -> line.assumptions().stream()).distinct().toList();
  }
}
