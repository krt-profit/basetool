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

import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Names the shops of the game as members read them, the same on every page (REQ-MAP-018). */
final class ShopNames {

  /** What the game writes before a shop's name: the size of its outpost, or what the entity is. */
  private static final Pattern TECHNICAL_PREFIX = Pattern.compile("^(?:SCShop|RS|XS|XL|XT|S|M|L)_");

  /** A run of characters that are neither letters nor digits. */
  private static final String GAP = "[^\\p{L}\\p{N}]+";

  /** What stands around a name once parts of it are gone. */
  private static final Pattern EDGES = Pattern.compile("^" + GAP + "|" + GAP + "$");

  /** Non-instantiable holder of static helpers. */
  private ShopNames() {}

  /**
   * Names a shop: a linked one as UEX names its terminal, any other by its tidied name in the game.
   *
   * @param terminalName the name of the linked UEX terminal, or {@code null} while unlinked
   * @param gameName the name of the shop's registry entry or entity
   * @param placeName the English name of the shop's starmap object, or {@code null}
   * @return the name to show
   */
  @NotNull
  static String shown(
      @Nullable String terminalName, @NotNull String gameName, @Nullable String placeName) {
    return terminalName == null ? tidy(gameName, placeName) : terminalName;
  }

  /**
   * Tidies a name of the game: without a technical prefix and the name of the shop's place, and
   * with spaces for underscores. Words written together stay together.
   *
   * @param gameName the name
   * @param placeName the name of the place, or {@code null}
   * @return the tidied name, or the name itself when nothing would be left
   */
  @Contract(pure = true)
  @NotNull
  static String tidy(@NotNull String gameName, @Nullable String placeName) {
    String bare = TECHNICAL_PREFIX.matcher(gameName).replaceFirst("");
    String place = StarmapNames.compact(placeName);
    String elsewhere = place == null ? bare : mention(place).matcher(bare).replaceAll(" ");
    String tidied = EDGES.matcher(elsewhere.replace('_', ' ')).replaceAll("");
    return tidied.isEmpty() ? gameName : tidied;
  }

  /**
   * Finds a place in a name of the game, however the place is separated there: {@code New Babbage}
   * matches {@code NewBabbage}, and only as whole words.
   *
   * @param place the compact name of the place
   * @return the pattern, with the separators around the place
   */
  @NotNull
  private static Pattern mention(@NotNull String place) {
    String letters =
        place
            .codePoints()
            .mapToObj(Character::toString)
            .collect(Collectors.joining("[^\\p{L}\\p{N}]*"));
    return Pattern.compile(
        "(?:^|" + GAP + ")" + letters + "(?:" + GAP + "|$)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  }
}
