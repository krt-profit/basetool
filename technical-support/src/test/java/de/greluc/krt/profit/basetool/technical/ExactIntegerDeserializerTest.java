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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.json.JsonMapper;

/** Verifies exact binding of selected integer fields (REQ-API-030). */
class ExactIntegerDeserializerTest {

  private final JsonMapper json = JsonMapper.builder().build();

  @ParameterizedTest
  @CsvSource({"0,0", "5.0,5", "2.5e1,25", "-2147483648,-2147483648", "2147483647.0,2147483647"})
  void wholeValuesSurvive(String token, int expected) {
    assertThat(read(token)).isEqualTo(expected);
  }

  @Test
  void absenceAndNullAreLeftToTheRequest() {
    assertThat(json.readValue("{}", Input.class).amount()).isNull();
    assertThat(read("null")).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "-0.5", "4.0000000000000000001", "25.9", "2147483648", "-2147483649.0",
        "1e-100000000", "1e100000000", "\"5\"", "true", "[]"
      })
  void inexactAndNonNumericValuesAreRejected(String token) {
    assertThatExceptionOfType(JacksonException.class).isThrownBy(() -> read(token));
  }

  private Integer read(String token) {
    return json.readValue("{\"amount\":" + token + "}", Input.class).amount();
  }

  /** A request field with exact integer binding. */
  private record Input(@JsonDeserialize(using = ExactIntegerDeserializer.class) Integer amount) {}
}
