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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import de.greluc.krt.profit.basetool.technical.DecimalLimits;
import java.math.BigDecimal;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.propertyeditors.CustomNumberEditor;

/**
 * Property editor that binds a {@link BigDecimal} form value, a blank one as {@code null}, and
 * refuses a text or a scale beyond {@link DecimalLimits} as a binding error (REQ-API-030).
 */
public class LimitedBigDecimalEditor extends CustomNumberEditor {

  /** Creates the editor; a blank text becomes {@code null}. */
  public LimitedBigDecimalEditor() {
    super(BigDecimal.class, true);
  }

  @Override
  public void setAsText(@Nullable String text) throws IllegalArgumentException {
    if (text != null && text.length() > DecimalLimits.MAX_TEXT_LENGTH) {
      throw new IllegalArgumentException(
          "Number exceeds the maximum length of " + DecimalLimits.MAX_TEXT_LENGTH);
    }
    super.setAsText(text);
    if (getValue() instanceof BigDecimal value && !DecimalLimits.isWithinScale(value)) {
      throw new IllegalArgumentException(
          "Number exceeds the maximum scale of " + DecimalLimits.MAX_SCALE_MAGNITUDE);
    }
  }
}
