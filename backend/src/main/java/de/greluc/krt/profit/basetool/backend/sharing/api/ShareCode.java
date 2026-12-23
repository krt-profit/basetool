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

package de.greluc.krt.profit.basetool.backend.sharing.api;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A share code: ten characters of Crockford Base32 (REQ-TRADE-088). Whoever knows it can open the
 * share, so its text form is masked (REQ-TRADE-089).
 *
 * @param value the ten characters in upper case, without separators
 */
public record ShareCode(@NotNull String value) {

  /** The Crockford Base32 alphabet: no I, L, O or U. */
  public static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

  /** How many characters a code has. */
  public static final int LENGTH = 10;

  /** Longer input is no code, however many separators it holds. */
  private static final int MAX_INPUT = 64;

  private static final Pattern FORMAT = Pattern.compile("[" + ALPHABET + "]{" + LENGTH + "}");
  private static final Pattern SEPARATORS = Pattern.compile("[\\s-]+");
  private static final int FIRST_GROUP_END = 4;
  private static final int SECOND_GROUP_END = 8;

  /**
   * Checks the characters.
   *
   * @param value the ten characters
   * @throws IllegalArgumentException when the value is no code; the message does not repeat it
   */
  public ShareCode {
    if (!FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("Not a share code");
    }
  }

  /**
   * Reads a code as a member types it: case, hyphens and white space do not count, I and L read as
   * 1 and O as 0.
   *
   * @param input the typed text
   * @return the code, or empty when the text is none
   */
  public static @NotNull Optional<ShareCode> parse(@Nullable String input) {
    if (input == null || input.length() > MAX_INPUT) {
      return Optional.empty();
    }
    String code =
        SEPARATORS
            .matcher(input)
            .replaceAll("")
            .toUpperCase(Locale.ROOT)
            .replace('I', '1')
            .replace('L', '1')
            .replace('O', '0');
    return FORMAT.matcher(code).matches() ? Optional.of(new ShareCode(code)) : Optional.empty();
  }

  /**
   * Writes the code in its three groups, as pages show it.
   *
   * @return the grouped code, for example {@code R7KQ-2M9X-PD}
   */
  public @NotNull String grouped() {
    return value.substring(0, FIRST_GROUP_END)
        + '-'
        + value.substring(FIRST_GROUP_END, SECOND_GROUP_END)
        + '-'
        + value.substring(SECOND_GROUP_END);
  }

  /**
   * Names the type without the code.
   *
   * @return a fixed text
   */
  @Override
  public @NotNull String toString() {
    return "ShareCode[***]";
  }
}
