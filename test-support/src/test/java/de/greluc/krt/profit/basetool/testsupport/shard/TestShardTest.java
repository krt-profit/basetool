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

package de.greluc.krt.profit.basetool.testsupport.shard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Verifies how a {@link TestShard} is read and which classes it holds. */
class TestShardTest {

  /** The package the sample class names live in, the one the frontend's E2E classes use. */
  private static final String PACKAGE = "de.greluc.krt.profit.basetool.frontend.e2e.";

  /** How many sample classes the partition checks spread over the shards. */
  private static final int SAMPLE_CLASSES = 200;

  /**
   * A missing or blank shard means the whole suite runs.
   *
   * @param value the unset shard
   */
  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void anUnsetShardRunsTheWholeSuite(String value) {
    assertThat(TestShard.parse(value)).isNull();
  }

  /** A written shard is read into its index and total, and written back the same way. */
  @Test
  void aWrittenShardIsReadAndWrittenBack() {
    TestShard shard = TestShard.parse(" 2/3 ");

    assertThat(shard).isEqualTo(new TestShard(2, 3));
    assertThat(shard).hasToString("2/3");
  }

  /**
   * Anything but {@code <index>/<total>} with {@code 1 <= index <= total} is refused, so a typo in
   * the workflow fails the run instead of running a wrong share of the suite.
   *
   * @param value the malformed shard
   */
  @ParameterizedTest
  @ValueSource(strings = {"0/2", "3/2", "2", "1/0", "a/b", "1/2/3", "-1/2", "1 / 2", "1/2000"})
  void aMalformedShardIsRefused(String value) {
    assertThatIllegalArgumentException().isThrownBy(() -> TestShard.parse(value));
  }

  /** The record refuses an index outside its total when it is built directly as well. */
  @Test
  void anIndexOutsideTheTotalIsRefused() {
    assertThatIllegalArgumentException().isThrownBy(() -> new TestShard(3, 2));
    assertThatIllegalArgumentException().isThrownBy(() -> new TestShard(0, 1));
  }

  /** A single shard holds every class. */
  @Test
  void theOnlyShardHoldsEveryClass() {
    TestShard only = new TestShard(1, 1);

    assertThat(sampleClasses()).allMatch(only::holds);
  }

  /** For two to four shards, every class belongs to exactly one of them, and none stays empty. */
  @Test
  void everyClassBelongsToExactlyOneShard() {
    for (int total = 2; total <= 4; total++) {
      List<TestShard> shards = shards(total);
      for (String className : sampleClasses()) {
        assertThat(shards.stream().filter(shard -> shard.holds(className)))
            .as("the shards of %d holding %s", total, className)
            .hasSize(1);
      }
      for (TestShard shard : shards) {
        assertThat(sampleClasses()).as("classes in shard %s", shard).anyMatch(shard::holds);
      }
    }
  }

  /**
   * A class whose name hashes to a negative number still lands in a shard, which a plain {@code %}
   * would miss.
   */
  @Test
  void aNegativeHashStillLandsInAShard() {
    String className = PACKAGE + "TouchClassLayoutE2eTest";
    assertThat(className.hashCode()).isNegative();

    assertThat(shards(2).stream().filter(shard -> shard.holds(className))).hasSize(1);
  }

  private static @NotNull List<TestShard> shards(int total) {
    return IntStream.rangeClosed(1, total).mapToObj(index -> new TestShard(index, total)).toList();
  }

  private static @NotNull List<String> sampleClasses() {
    return IntStream.range(0, SAMPLE_CLASSES)
        .mapToObj(i -> PACKAGE + "Flow" + i + "E2eTest")
        .toList();
  }
}
