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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.EngineDescriptor;
import org.junit.platform.engine.support.descriptor.MethodSource;

/** Verifies which discovered tests a {@link TestShardFilter} keeps. */
class TestShardFilterTest {

  private static final String OUTER = "de.greluc.krt.profit.basetool.frontend.e2e.SampleE2eTest";

  private static final String NESTED = OUTER + "$WhenSigned";

  /** Without a shard every test stays, whatever its class. */
  @Test
  void withoutAShardEveryTestStays() {
    TestShardFilter filter = new TestShardFilter(null);

    assertThat(filter.apply(nestedMethod()).included()).isTrue();
  }

  /**
   * A method in a nested class stays in exactly the shard its top-level class belongs to, so the
   * class's {@code @BeforeAll} and shared state never span two shards.
   */
  @Test
  void aNestedMethodGoesWithItsTopLevelClass() {
    TestDescriptor method = nestedMethod();

    for (TestShard shard : List.of(new TestShard(1, 2), new TestShard(2, 2))) {
      assertThat(new TestShardFilter(shard).apply(method).included())
          .as("shard %s keeps the method", shard)
          .isEqualTo(shard.holds(OUTER));
    }
  }

  /** The class looked up for a nested method is the outermost one, not the nested class. */
  @Test
  void theTopLevelClassIsTheOutermostClassSource() {
    assertThat(TestShardFilter.topLevelClassName(nestedMethod())).contains(OUTER);
  }

  /** A test without any class source cannot be assigned and therefore runs in every shard. */
  @Test
  void aTestWithoutAClassRunsInEveryShard() {
    TestDescriptor engine = new EngineDescriptor(UniqueId.forEngine("sample"), "sample");
    TestDescriptor orphan = child(engine, "orphan", null, TestDescriptor.Type.TEST);

    assertThat(TestShardFilter.topLevelClassName(orphan)).isEmpty();
    assertThat(new TestShardFilter(new TestShard(1, 2)).apply(orphan).included()).isTrue();
    assertThat(new TestShardFilter(new TestShard(2, 2)).apply(orphan).included()).isTrue();
  }

  /** The launcher's no-argument constructor reads the shard from the system property. */
  @Test
  void theLauncherConstructorReadsTheSystemProperty() {
    String previous = System.getProperty(TestShardFilter.PROPERTY);
    TestShard first = new TestShard(1, 2);
    TestShard second = new TestShard(2, 2);
    TestShard holding = first.holds(OUTER) ? first : second;
    TestShard other = holding.equals(first) ? second : first;
    try {
      System.setProperty(TestShardFilter.PROPERTY, holding.toString());
      assertThat(new TestShardFilter().apply(nestedMethod()).included()).isTrue();
      System.setProperty(TestShardFilter.PROPERTY, other.toString());
      assertThat(new TestShardFilter().apply(nestedMethod()).excluded()).isTrue();
    } finally {
      if (previous == null) {
        System.clearProperty(TestShardFilter.PROPERTY);
      } else {
        System.setProperty(TestShardFilter.PROPERTY, previous);
      }
    }
  }

  private static @NotNull TestDescriptor nestedMethod() {
    TestDescriptor engine = new EngineDescriptor(UniqueId.forEngine("sample"), "sample");
    TestDescriptor outer =
        child(engine, "outer", ClassSource.from(OUTER), TestDescriptor.Type.CONTAINER);
    TestDescriptor nested =
        child(outer, "nested", ClassSource.from(NESTED), TestDescriptor.Type.CONTAINER);
    return child(nested, "method", MethodSource.from(NESTED, "runs"), TestDescriptor.Type.TEST);
  }

  private static @NotNull TestDescriptor child(
      @NotNull TestDescriptor parent,
      @NotNull String segment,
      @Nullable TestSource source,
      TestDescriptor.Type type) {
    TestDescriptor descriptor =
        new AbstractTestDescriptor(parent.getUniqueId().append(segment, segment), segment, source) {
          @Override
          public Type getType() {
            return type;
          }
        };
    parent.addChild(descriptor);
    return descriptor;
  }
}
