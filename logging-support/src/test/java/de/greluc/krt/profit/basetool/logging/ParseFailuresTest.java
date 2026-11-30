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

package de.greluc.krt.profit.basetool.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that {@link ParseFailures} names the failure, its position and its property path while no
 * part of the input it failed on reaches the description (REQ-OBS-004).
 */
class ParseFailuresTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final JsonMapper STRICT =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

  /**
   * A bound row with a numeric and a text field.
   *
   * @param name the row's name
   * @param count the row's count
   */
  record Row(String name, Integer count) {}

  /**
   * A wrapper around rows, so a failure deep in a tree has a path.
   *
   * @param rows the rows
   */
  record Rows(List<Row> rows) {}

  @Test
  void aSyntaxErrorIsDescribedByClassAndPositionWithoutTheToken() {
    JacksonException failure =
        catchThrowableOfType(
            JacksonException.class, () -> MAPPER.readTree("{\n  \"a\": 1,\n  \"b\": " + MARKER));

    assertThat(failure.getMessage()).contains(MARKER);
    assertThat(ParseFailures.describe(failure))
        .isEqualTo("exception=" + failure.getClass().getSimpleName() + " line=3 column=8")
        .doesNotContain(MARKER);
  }

  @Test
  void aTypeMismatchIsDescribedByItsPropertyPathWithoutTheValue() {
    JacksonException failure =
        catchThrowableOfType(
            JacksonException.class,
            () ->
                MAPPER.readValue(
                    "{\"rows\":[{\"name\":\"a\"},{\"name\":\"b\",\"count\":\"" + MARKER + "\"}]}",
                    Rows.class));

    assertThat(failure.getMessage()).contains(MARKER);
    assertThat(ParseFailures.describe(failure))
        .startsWith("exception=" + failure.getClass().getSimpleName() + " line=1 column=")
        .endsWith(" path=rows[1].count")
        .doesNotContain(MARKER);
  }

  @Test
  void aConversionOfATreeIsDescribedByItsPathAlone() {
    JsonNode tree = MAPPER.readTree("[{\"name\":\"a\",\"count\":\"" + MARKER + "\"}]");

    JacksonException failure =
        catchThrowableOfType(
            JacksonException.class,
            () -> MAPPER.convertValue(tree, new TypeReference<List<Row>>() {}));

    assertThat(ParseFailures.describe(failure))
        .isEqualTo("exception=" + failure.getClass().getSimpleName() + " path=[0].count");
  }

  @Test
  void anUnknownPropertyNameIsNeverRendered() {
    JacksonException failure =
        catchThrowableOfType(
            JacksonException.class,
            () -> STRICT.readValue("{\"name\":\"a\",\"" + MARKER + "\":1}", Row.class));

    assertThat(failure.getMessage()).contains(MARKER);
    assertThat(ParseFailures.describe(failure))
        .endsWith(" path=" + ParseFailures.UNNAMED)
        .doesNotContain(MARKER);
  }

  @Test
  void aMapKeyThatIsNoIdentifierIsNotRendered() {
    JacksonException failure =
        catchThrowableOfType(
            JacksonException.class,
            () ->
                MAPPER.readValue(
                    "{\"" + MARKER + " in a sentence\": [1]}",
                    new TypeReference<Map<String, String>>() {}));

    assertThat(ParseFailures.describe(failure))
        .endsWith(" path=" + ParseFailures.UNNAMED)
        .doesNotContain(MARKER);
  }

  @Test
  void aWrappedJacksonFailureNamesBothClassesAndKeepsTheWrappersMessageOut() {
    JacksonException parse =
        catchThrowableOfType(JacksonException.class, () -> MAPPER.readTree("[" + MARKER + "]"));
    IllegalStateException wrapper =
        new IllegalStateException("JSON decoding error: " + parse.getMessage(), parse);

    assertThat(ParseFailures.isJacksonFailure(wrapper)).isTrue();
    assertThat(ParseFailures.describe(wrapper))
        .startsWith(
            "exception=IllegalStateException cause=" + parse.getClass().getSimpleName() + " line=1")
        .doesNotContain(MARKER);
  }

  @Test
  void aFailureWithoutAJacksonCauseIsDescribedByItsClassAlone() {
    IllegalArgumentException failure =
        new IllegalArgumentException("Invalid UUID string: " + MARKER);

    assertThat(ParseFailures.isJacksonFailure(failure)).isFalse();
    assertThat(ParseFailures.isJacksonFailure(null)).isFalse();
    assertThat(ParseFailures.describe(failure)).isEqualTo("exception=IllegalArgumentException");
  }
}
