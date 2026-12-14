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

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A p4kx version as {@code source.toolVersion} names it, in semantic versioning: {@code
 * major.minor.patch}, an optional pre-release after {@code -} and optional build metadata after
 * {@code +} (REQ-P4K-001).
 *
 * @param major the major version
 * @param minor the minor version
 * @param patch the patch version
 * @param preRelease whether the version is a pre-release, which precedes its release
 */
record P4kToolVersion(int major, int minor, int patch, boolean preRelease)
    implements Comparable<P4kToolVersion> {

  /** The oldest p4kx version whose reduced catalogue the import reads. */
  static final P4kToolVersion OLDEST_READ = new P4kToolVersion(0, 5, 2, false);

  /** A semantic version: three numbers, an optional pre-release and optional build metadata. */
  private static final Pattern FORMAT =
      Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)(-[0-9A-Za-z.-]+)?(\\+[0-9A-Za-z.-]+)?");

  /** Orders versions by their numbers, a pre-release before its release. */
  private static final Comparator<P4kToolVersion> ORDER =
      Comparator.comparingInt(P4kToolVersion::major)
          .thenComparingInt(P4kToolVersion::minor)
          .thenComparingInt(P4kToolVersion::patch)
          .thenComparing(version -> !version.preRelease());

  /**
   * Reads a version.
   *
   * @param text the version text, or {@code null}
   * @return the version, or {@code null} when the text is absent, no semantic version or holds a
   *     number beyond an {@code int}
   */
  @Nullable
  @Contract(pure = true)
  static P4kToolVersion parse(@Nullable String text) {
    if (text == null) {
      return null;
    }
    Matcher matcher = FORMAT.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    try {
      return new P4kToolVersion(
          Integer.parseInt(matcher.group(1)),
          Integer.parseInt(matcher.group(2)),
          Integer.parseInt(matcher.group(3)),
          matcher.group(4) != null);
    } catch (NumberFormatException _) {
      return null;
    }
  }

  /**
   * Whether a version text names a p4kx whose reduced catalogue the import reads.
   *
   * @param text the version text, or {@code null}
   * @return {@code true} when it is a semantic version not older than {@link #OLDEST_READ}
   */
  @Contract(pure = true)
  static boolean isRead(@Nullable String text) {
    P4kToolVersion version = parse(text);
    return version != null && version.compareTo(OLDEST_READ) >= 0;
  }

  @Override
  public int compareTo(@NotNull P4kToolVersion other) {
    return ORDER.compare(this, other);
  }
}
