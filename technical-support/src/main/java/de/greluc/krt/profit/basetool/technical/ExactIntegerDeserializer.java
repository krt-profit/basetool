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

package de.greluc.krt.profit.basetool.technical;

import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/** Reads a JSON number as a whole 32-bit value within the scale limit of REQ-API-030. */
public final class ExactIntegerDeserializer extends ValueDeserializer<Integer> {

  /**
   * Rejects non-numeric tokens, excessive scales and values that need rounding or truncation.
   *
   * @param parser JSON reader positioned on the number
   * @param context binding context for reporting an invalid input
   * @return the exact signed 32-bit value
   */
  @Override
  public @NotNull Integer deserialize(
      @NotNull JsonParser parser, @NotNull DeserializationContext context) {
    if (parser.isExpectedNumberIntToken()) {
      return parser.getIntValue();
    }
    if (!parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
      return context.reportInputMismatch(this, "Expected a number");
    }
    BigDecimal value = parser.getDecimalValue();
    if (!DecimalLimits.isWithinScale(value)) {
      return context.reportInputMismatch(
          this, "Number exceeds the maximum scale of %d", DecimalLimits.MAX_SCALE_MAGNITUDE);
    }
    try {
      return value.intValueExact();
    } catch (ArithmeticException _) {
      return context.reportInputMismatch(this, "Expected a whole 32-bit number");
    }
  }
}
