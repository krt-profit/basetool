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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.json.JsonMapper;

/** Verifies which decimal numbers the REST layer's JSON mapper reads (REQ-API-030). */
class JacksonConfigTest {

  private final JsonMapper mapper = mapper();

  /**
   * A body with a decimal in every position a request can carry one.
   *
   * @param amount a property
   * @param amounts list elements
   * @param byName map values
   */
  record Decimals(BigDecimal amount, List<BigDecimal> amounts, Map<String, BigDecimal> byName) {}

  @ParameterizedTest
  @ValueSource(
      strings = {
        "0",
        "500.00",
        "-12.3456",
        "1000000000",
        "1.7976931348623157E308",
        "2.2250738585072014E-308",
        "4.9E-324",
        "1E+325",
        "1E-325"
      })
  void aDecimalWithinTheLimitKeepsItsValueAndScale(String number) {
    assertThat(read("{\"amount\":" + number + "}").amount()).isEqualTo(new BigDecimal(number));
    assertThat(read("{\"amount\":\"" + number + "\"}").amount()).isEqualTo(new BigDecimal(number));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "999999999999999.9999",
        "-999999999999999.9999",
        "999999999999999",
        "1000000000000.0",
        "0.0001",
        "-0.0001",
        "0.0"
      })
  void theLargestAndSmallestStorableAmountsAreRead(String number) {
    assertThat(read("{\"amount\":" + number + "}").amount()).isEqualTo(new BigDecimal(number));
  }

  @ParameterizedTest
  @ValueSource(strings = {"1E+326", "-1E+326", "1E-326", "-1E-326", "0E+326", "0E-326"})
  void aDecimalBeyondTheLimitIsRefusedInEveryPosition(String number) {
    assertRefused("{\"amount\":" + number + "}");
    assertRefused("{\"amount\":\"" + number + "\"}");
    assertRefused("{\"amounts\":[1," + number + "]}");
    assertRefused("{\"byName\":{\"x\":" + number + "}}");
    assertThatThrownBy(() -> mapper.readValue(number, BigDecimal.class))
        .isInstanceOf(DatabindException.class);
  }

  @Test
  void anAbsentNullOrEmptyDecimalStaysNull() {
    assertThat(read("{}").amount()).isNull();
    assertThat(read("{\"amount\":null}").amount()).isNull();
    assertThat(read("{\"amount\":\"\"}").amount()).isNull();
  }

  private Decimals read(String json) {
    return mapper.readValue(json, Decimals.class);
  }

  private void assertRefused(String json) {
    assertThatThrownBy(() -> read(json)).isInstanceOf(DatabindException.class);
  }

  private static JsonMapper mapper() {
    JsonMapper.Builder builder = JsonMapper.builder();
    new JacksonConfig().appJsonMapperBuilderCustomizer().customize(builder);
    return builder.build();
  }
}
