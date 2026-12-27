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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Writes a route's stops as one line of text and shortens it by the one rule of REQ-TRADE-079:
 * whole names drop out of the middle, and no name is ever cut.
 */
public final class StopSequenceText {

  /** The budget of an audit row's subject label, in characters. */
  public static final int AUDIT_LABEL_BUDGET = 255;

  /** The budget of a route's prefilled name, its titles and its list rows, in characters. */
  public static final int DISPLAY_BUDGET = 80;

  private static final String ARROW = " → ";

  /** A sequence of so few names has none in the middle to drop. */
  private static final int SHORTEST_NAMES = 2;

  private StopSequenceText() {}

  /**
   * Writes the stops in order; a place at consecutive stops counts once.
   *
   * @param stopNames the names of the stops in route order
   * @param budget the characters the text should fit in
   * @return the full sequence when it fits, else "first → second → … (+n) → last" when that fits,
   *     else "first → … (+n) → last", even over the budget; n counts the names left out
   */
  @NotNull
  public static String of(@NotNull List<String> stopNames, int budget) {
    List<String> names = withoutRepeats(stopNames);
    String full = String.join(ARROW, names);
    if (full.length() <= budget || names.size() <= SHORTEST_NAMES) {
      return full;
    }
    String withSecond = shortened(names, SHORTEST_NAMES);
    return names.size() > SHORTEST_NAMES + 1 && withSecond.length() <= budget
        ? withSecond
        : shortened(names, 1);
  }

  /**
   * Keeps the first names and the last one and counts the names between them.
   *
   * @param names the names in order, more than {@code leading} plus one
   * @param leading how many names stay at the front
   * @return the shortened text
   */
  @NotNull
  private static String shortened(@NotNull List<String> names, int leading) {
    int dropped = names.size() - leading - 1;
    return String.join(ARROW, names.subList(0, leading))
        + ARROW
        + "… (+"
        + dropped
        + ")"
        + ARROW
        + names.getLast();
  }

  @NotNull
  private static List<String> withoutRepeats(@NotNull List<String> stopNames) {
    List<String> names = new ArrayList<>(stopNames.size());
    for (String name : stopNames) {
      if (names.isEmpty() || !names.getLast().equals(name)) {
        names.add(name);
      }
    }
    return names;
  }
}
