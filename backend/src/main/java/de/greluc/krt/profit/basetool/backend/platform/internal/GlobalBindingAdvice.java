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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.technical.LimitedBigDecimalEditor;
import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

/**
 * Registers the {@link NormalizedStringEditor} for every bound {@code String} request property:
 * trimmed, NFC-normalized and capped at {@link StringNormalization#MAX_FREE_TEXT_LENGTH}, and the
 * {@link LimitedBigDecimalEditor} for every bound {@link BigDecimal}.
 */
@ControllerAdvice
public class GlobalBindingAdvice {
  /**
   * Registers a trimming {@link NormalizedStringEditor} capped at {@link
   * StringNormalization#MAX_FREE_TEXT_LENGTH} for every {@code String} binding target and the
   * limiting editor for every {@link BigDecimal} one.
   *
   * @param binder Spring's data binder for the current request
   */
  @InitBinder
  public void initBinder(@NotNull WebDataBinder binder) {
    binder.registerCustomEditor(
        String.class, new NormalizedStringEditor(StringNormalization.MAX_FREE_TEXT_LENGTH, true));
    binder.registerCustomEditor(BigDecimal.class, new LimitedBigDecimalEditor());
  }
}
