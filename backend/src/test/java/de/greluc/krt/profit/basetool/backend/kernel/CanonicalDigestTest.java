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

package de.greluc.krt.profit.basetool.backend.kernel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The canonical digest is the SHA-256 of a fixed, type-tagged encoding (ADR-0447): each case below
 * spells the encoding out byte by byte, so a change of the stored format fails here.
 */
class CanonicalDigestTest {

  /**
   * A record of two components.
   *
   * @param count the first component
   * @param label the second component
   */
  record Pair(int count, @Nullable String label) {}

  @ParameterizedTest(name = "{argumentSetName}")
  @MethodSource("encodings")
  void theDigestIsTheSha256OfTheSpelledOutEncoding(@Nullable Object value, String encoding)
      throws NoSuchAlgorithmException {
    byte[] bytes = HexFormat.of().parseHex(encoding.replace(" ", ""));

    assertThat(CanonicalDigest.of(value))
        .isEqualTo(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  /**
   * Spells out the encoding of one value of each type in hex, a space between tag, length and
   * content.
   *
   * @return the values and their encodings
   */
  static Stream<Arguments> encodings() {
    return Stream.of(
        encoding("null", null, "00"),
        encoding("false", false, "01"),
        encoding("true", true, "02"),
        encoding("integer", 258, "03 00000102"),
        encoding("long", -2L, "04 fffffffffffffffe"),
        encoding("double", 1.50, "05 00000003 312e35"),
        encoding("decimal without trailing zeros", new BigDecimal("10.00"), "06 00000002 3130"),
        encoding("text in UTF-8", "ä", "07 00000002 c3a4"),
        encoding("identifier", new UUID(1, 2), "08 0000000000000001 0000000000000002"),
        encoding("instant", Instant.ofEpochSecond(1, 5), "09 0000000000000001 00000005"),
        encoding("duration", Duration.ofSeconds(1, 5), "0f 0000000000000001 00000005"),
        encoding("constant", DayOfWeek.MONDAY, "0a 00000006 4d4f4e444159"),
        encoding("list", List.of(1, "a"), "0b 00000002 03 00000001 07 00000001 61"),
        encoding("record", new Pair(1, null), "0c 00000002 03 00000001 00"));
  }

  @Test
  void neighbouringValuesDoNotRunIntoEachOther() {
    assertThat(CanonicalDigest.of(List.of("ab", "c")))
        .isNotEqualTo(CanonicalDigest.of(List.of("a", "bc")));
    assertThat(CanonicalDigest.of(new Pair(1, "")))
        .isNotEqualTo(CanonicalDigest.of(new Pair(1, null)));
    assertThat(CanonicalDigest.of(List.of(List.of(), List.of(1))))
        .isNotEqualTo(CanonicalDigest.of(List.of(List.of(1), List.of())));
  }

  @Test
  void equalNumbersOfDifferentTypesAreDifferentValues() {
    assertThat(
            Stream.of(1, 1L, 1.0, BigDecimal.ONE, "1")
                .map(CanonicalDigest::of)
                .map(Arrays::toString)
                .distinct())
        .hasSize(5);
  }

  @Test
  void aDecimalIsTheSameWhateverItsScale() {
    assertThat(CanonicalDigest.of(new BigDecimal("1000.50")))
        .isEqualTo(CanonicalDigest.of(new BigDecimal("1000.5000")));
  }

  @Test
  void aSetsDigestIgnoresItsOrderButNotItsElements() {
    Set<String> forwards = new LinkedHashSet<>(List.of("a", "b", "c"));
    Set<String> backwards = new LinkedHashSet<>(List.of("c", "b", "a"));

    assertThat(CanonicalDigest.of(forwards)).isEqualTo(CanonicalDigest.of(backwards));
    assertThat(CanonicalDigest.of(forwards)).isNotEqualTo(CanonicalDigest.of(Set.of("a", "b")));
    assertThat(CanonicalDigest.of(Set.of("a"))).isNotEqualTo(CanonicalDigest.of(List.of("a")));
  }

  @Test
  void aMapsDigestIgnoresItsOrderButNotWhichValueAKeyHas() {
    Map<String, Integer> forwards = new LinkedHashMap<>();
    forwards.put("a", 1);
    forwards.put("b", 2);
    Map<String, Integer> backwards = new LinkedHashMap<>();
    backwards.put("b", 2);
    backwards.put("a", 1);

    assertThat(CanonicalDigest.of(forwards)).isEqualTo(CanonicalDigest.of(backwards));
    assertThat(CanonicalDigest.of(forwards))
        .isNotEqualTo(CanonicalDigest.of(Map.of("a", 2, "b", 1)));
  }

  @Test
  void aTypeTheEncodingDoesNotKnowIsRefused() {
    assertThatThrownBy(() -> CanonicalDigest.of(List.of(Optional.empty())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(Optional.class.getName());
  }

  private static Arguments encoding(String name, @Nullable Object value, String encoding) {
    return Arguments.argumentSet(name, value, encoding);
  }
}
