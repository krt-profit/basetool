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

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/** Names the damage types of the game. */
@Component
@RequiredArgsConstructor
class DamageTypes {

  /** What stands between the amounts of two damage types. */
  static final String SEPARATOR = " · ";

  private static final String NAME = "loadout.damageType.";

  private final MessageSource messages;

  /**
   * Names a damage type.
   *
   * @param type the type as the backend names it
   * @param locale the page's language
   * @return its name, or the type itself when the page has no word for it
   */
  @NotNull
  String name(@NotNull String type, @NotNull Locale locale) {
    String name = messages.getMessage(NAME + type.toLowerCase(Locale.ROOT), null, type, locale);
    return name == null ? type : name;
  }
}
