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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Covers the form of a share code and what a member may type for it (REQ-TRADE-088). */
class ShareCodeTest {

  private static final String CODE = "R1KQ2M9X0D";

  @ParameterizedTest
  @ValueSource(
      strings = {
        CODE,
        "r1kq2m9x0d",
        "R1KQ-2M9X-0D",
        " r1kq 2m9x\t0d ",
        "RIKQ-2M9X-OD",
        "rlkq-2m9x-od",
        "R-1-K-Q-2-M-9-X-0-D"
      })
  void typedForms_readAsOneCode(String typed) {
    assertThat(ShareCode.parse(typed)).contains(new ShareCode(CODE));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(
      strings = {
        "",
        " ",
        "R1KQ2M9X0",
        "R1KQ2M9X0DD",
        "R1KQ2M9XUD",
        "R1KQ2M9X\u00c4D",
        "R1KQ_2M9X_0D"
      })
  void otherText_isNoCode(String typed) {
    assertThat(ShareCode.parse(typed)).isEmpty();
  }

  @Test
  void overlongInput_isNoCode_evenIfOnlySeparatorsFollow() {
    assertThat(ShareCode.parse(CODE + "-".repeat(100))).isEmpty();
  }

  @Test
  void aPageShowsThreeGroups() {
    assertThat(new ShareCode(CODE).grouped()).isEqualTo("R1KQ-2M9X-0D");
  }

  @Test
  void theTextForm_andARefusal_doNotTellTheCode() {
    assertThat(new ShareCode(CODE).toString()).doesNotContain(CODE);
    assertThatThrownBy(() -> new ShareCode("R1KQ2M9XUD"))
        .isInstanceOf(IllegalArgumentException.class)
        .message()
        .doesNotContain("R1KQ2M9XUD");
  }
}
