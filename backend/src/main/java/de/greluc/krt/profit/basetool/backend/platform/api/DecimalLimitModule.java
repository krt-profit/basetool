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

package de.greluc.krt.profit.basetool.backend.platform.api;

import de.greluc.krt.profit.basetool.technical.DecimalLimits;
import java.math.BigDecimal;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.NumberDeserializers;
import tools.jackson.databind.module.SimpleModule;

/**
 * Jackson module that bounds the scale of every {@link BigDecimal} a mapper reads (REQ-API-030),
 * for each mapper that reads JSON from outside the application.
 */
public class DecimalLimitModule extends SimpleModule {

  /** Creates the module with the limiting {@link BigDecimal} deserializer. */
  public DecimalLimitModule() {
    addDeserializer(BigDecimal.class, new LimitedBigDecimalDeserializer());
  }

  /**
   * Reads a {@link BigDecimal} as the default deserializer does and refuses a number beyond {@link
   * DecimalLimits#MAX_SCALE_MAGNITUDE} as a mismatched input.
   */
  private static final class LimitedBigDecimalDeserializer
      extends NumberDeserializers.BigDecimalDeserializer {

    @Nullable
    @Override
    public BigDecimal deserialize(JsonParser p, DeserializationContext ctxt) {
      BigDecimal value = super.deserialize(p, ctxt);
      if (value != null && !DecimalLimits.isWithinScale(value)) {
        return ctxt.reportInputMismatch(
            this, "Number exceeds the maximum scale of %d", DecimalLimits.MAX_SCALE_MAGNITUDE);
      }
      return value;
    }
  }
}
