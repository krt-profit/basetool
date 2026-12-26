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

import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.PostDiscoveryFilter;

/**
 * Keeps only the tests of one {@link TestShard}: a test stays when its top-level class belongs to
 * the shard the {@value #PROPERTY} system property names, and every test stays when the property is
 * unset (REQ-OPS-066, REQ-OPS-074).
 *
 * <p>A source set turns it on by listing this class in its {@code
 * META-INF/services/org.junit.platform.launcher.PostDiscoveryFilter}. A nested class goes with its
 * top-level class, so a class's shared state and its {@code @BeforeAll} stay in one shard.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class TestShardFilter implements PostDiscoveryFilter {

  /** The system property that names the shard a test JVM runs, written {@code <index>/<total>}. */
  public static final String PROPERTY = "basetool.test.shard";

  /** The shard this JVM runs, or {@code null} when it runs the whole suite. */
  private final @Nullable TestShard shard;

  /**
   * Reads the shard from the {@value #PROPERTY} system property; the JUnit launcher calls this.
   *
   * @throws IllegalArgumentException if the property is set but is not a valid shard
   */
  public TestShardFilter() {
    this(TestShard.parse(System.getProperty(PROPERTY)));
  }

  /**
   * Keeps the descriptor when its top-level class belongs to this filter's shard.
   *
   * @param descriptor a test the launcher discovered
   * @return included when no shard is set, when the descriptor has no class, or when its class
   *     belongs to the shard; excluded otherwise
   */
  @Override
  public @NotNull FilterResult apply(TestDescriptor descriptor) {
    if (shard == null) {
      return FilterResult.included("no test shard is set");
    }
    return topLevelClassName(descriptor)
        .map(className ->
            FilterResult.includedIf(
                shard.holds(className),
                () -> className + " belongs to test shard " + shard,
                () -> className + " belongs to another test shard than " + shard))
        .orElseGet(() -> FilterResult.included("no test class to assign a test shard to"));
  }

  /**
   * Finds the outermost class among the descriptor and its ancestors.
   *
   * @param descriptor the test whose class is wanted
   * @return the fully qualified name of the top-level class, or empty when no ancestor is a class
   */
  static @NotNull Optional<String> topLevelClassName(@NotNull TestDescriptor descriptor) {
    String outermost = null;
    for (TestDescriptor current = descriptor;
        current != null;
        current = current.getParent().orElse(null)) {
      if (current.getSource().orElse(null) instanceof ClassSource source) {
        outermost = source.getClassName();
      }
    }
    return Optional.ofNullable(outermost);
  }
}
