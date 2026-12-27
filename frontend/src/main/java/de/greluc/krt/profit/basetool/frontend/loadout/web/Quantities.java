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

import java.math.BigDecimal;
import java.math.MathContext;
import java.text.NumberFormat;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/** Writes the calculator's numbers in the page's language with their unit. */
@Component
@RequiredArgsConstructor
class Quantities {

  /** From this amount on a decimal place says nothing a reader needs. */
  private static final double WHOLE_FROM = 100.0d;

  private static final int SMALL_AMOUNT_DECIMALS = 2;

  /** The digits of an amount below 1, such as the damage a shot loses per metre. */
  private static final MathContext FRACTION_DIGITS = new MathContext(3);

  /**
   * The decimals of an amount below 1; what is left of a difference of equal sums is below them.
   */
  private static final int FRACTION_DECIMALS = 6;

  /** What a speed in metres per second is divided by for {@link #KILOMETER_PER_SECOND}. */
  static final double METERS_PER_KILOMETER = 1_000.0d;

  /** The unit quantum speeds are written in. */
  static final String KILOMETER_PER_SECOND = "KILOMETER_PER_SECOND";

  private static final String UNIT = "loadout.unit.";

  private final MessageSource messages;

  /**
   * Writes a plain number.
   *
   * @param value the number
   * @param locale the page's language
   * @return the grouped number: whole from 100 on, with at most two decimals from 1 on, else with
   *     three significant digits
   */
  @NotNull
  String plain(double value, @NotNull Locale locale) {
    NumberFormat format = NumberFormat.getNumberInstance(locale);
    double size = Math.abs(value);
    if (size < 1.0d) {
      format.setMaximumFractionDigits(FRACTION_DECIMALS);
      return format.format(BigDecimal.valueOf(value).round(FRACTION_DIGITS));
    }
    format.setMaximumFractionDigits(size >= WHOLE_FROM ? 0 : SMALL_AMOUNT_DECIMALS);
    return format.format(value);
  }

  /**
   * Writes a number with a unit.
   *
   * @param value the number
   * @param unit the unit's part of the message key {@code loadout.unit.<unit>}
   * @param locale the page's language
   * @return the number with its unit
   */
  @NotNull
  String of(double value, @NotNull String unit, @NotNull Locale locale) {
    return messages.getMessage(UNIT + unit, new Object[] {plain(value, locale)}, locale);
  }

  /**
   * Writes a quantum speed in kilometres per second.
   *
   * @param metersPerSecond the speed in metres per second
   * @param locale the page's language
   * @return the speed with its unit
   */
  @NotNull
  String quantumSpeed(double metersPerSecond, @NotNull Locale locale) {
    return of(metersPerSecond / METERS_PER_KILOMETER, KILOMETER_PER_SECOND, locale);
  }
}
