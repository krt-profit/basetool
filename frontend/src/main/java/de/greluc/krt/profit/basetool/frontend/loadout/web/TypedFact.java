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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFactDto;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * A stored value split into what it is and the damage type it holds for. The catalogue names such a
 * fact {@code <value>_<TYPE>}, one of a range also {@code _MIN} or {@code _MAX}.
 *
 * @param label what the value is, the same for every damage type and both ends of a range
 * @param type the damage type, empty for a value of all
 * @param stated the stored value
 */
record TypedFact(@NotNull String label, @NotNull String type, @NotNull LoadoutFactDto stated) {

  private static final Pattern TYPED =
      Pattern.compile(
          "(\\w+)_(PHYSICAL|ENERGY|DISTORTION|THERMAL|BIOCHEMICAL|STUN)(?:_(?:MIN|MAX))?");

  /**
   * Splits a stored value.
   *
   * @param stated the stored value
   * @return its parts
   */
  static @NotNull TypedFact of(@NotNull LoadoutFactDto stated) {
    Matcher typed = TYPED.matcher(stated.fact());
    return typed.matches()
        ? new TypedFact(typed.group(1), typed.group(2).toLowerCase(Locale.ROOT), stated)
        : new TypedFact(stated.fact(), "", stated);
  }
}
