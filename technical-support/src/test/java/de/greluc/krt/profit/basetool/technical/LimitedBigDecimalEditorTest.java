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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Verifies the editor's handling of blanks and of the number limits. */
class LimitedBigDecimalEditorTest {

  private final LimitedBigDecimalEditor editor = new LimitedBigDecimalEditor();

  @Test
  void blanksAreIgnoredAndABlankTextIsNull() {
    editor.setAsText(" 1 000.50 ");
    assertThat(editor.getValue()).isEqualTo(new BigDecimal("1000.50"));

    editor.setAsText("  ");
    assertThat(editor.getValue()).isNull();

    editor.setAsText(null);
    assertThat(editor.getValue()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E+326", "1E-326", "abc"})
  void aNumberBeyondTheLimitIsRefused(String text) {
    assertThatIllegalArgumentException().isThrownBy(() -> editor.setAsText(text));
  }
}
