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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The p4kx version the reduced catalogue names and the oldest one the import reads (REQ-P4K-001).
 */
class P4kToolVersionTest {

  @Test
  void aVersion_isReadWithItsNumbersAndPreRelease() {
    assertThat(P4kToolVersion.parse("0.5.6")).isEqualTo(new P4kToolVersion(0, 5, 6, false));
    assertThat(P4kToolVersion.parse("1.10.0-rc.1+build.3"))
        .isEqualTo(new P4kToolVersion(1, 10, 0, true));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "0.5", "0.5.6.1", "v0.5.6", "0.5.x", "0.5.6-"})
  void aTextThatIsNoSemanticVersion_isNoVersion(String text) {
    assertThat(P4kToolVersion.parse(text)).isNull();
    assertThat(P4kToolVersion.isRead(text)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"2147483648.0.0", "0.2147483648.0", "0.5.99999999999"})
  void aVersionWithANumberBeyondAnInt_isNoVersion(String text) {
    assertThat(P4kToolVersion.parse(text)).isNull();
    assertThat(P4kToolVersion.isRead(text)).isFalse();
  }

  @Test
  void aVersionWithTenDigits_isRead() {
    assertThat(P4kToolVersion.parse("1234567890.0.0"))
        .isEqualTo(new P4kToolVersion(1234567890, 0, 0, false));
  }

  @Test
  void noText_isNoVersion() {
    assertThat(P4kToolVersion.parse(null)).isNull();
    assertThat(P4kToolVersion.isRead(null)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.5.6", "0.5.10", "0.6.0", "1.0.0", "0.5.7-rc.1", "0.5.6+local"})
  void aVersionFrom056On_isRead(String text) {
    assertThat(P4kToolVersion.isRead(text)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.5.5", "0.5.6-rc.2", "0.4.99", "0.0.0"})
  void aVersionBefore056_isNotRead(String text) {
    assertThat(P4kToolVersion.isRead(text)).isFalse();
  }
}
