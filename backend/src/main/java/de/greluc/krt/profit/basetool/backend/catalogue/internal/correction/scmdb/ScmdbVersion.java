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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A build as scmdb names it, e.g. {@code 4.10.3-live.13220821}: the game version, the channel and
 * the P4 change number the file was made from.
 *
 * @param text the version as scmdb writes it
 * @param channel the channel in lower case, e.g. {@code live}
 * @param changeNumber the P4 change number
 */
public record ScmdbVersion(@NotNull String text, @NotNull String channel, long changeNumber) {

  /** The longest version text the state keeps. */
  static final int MAX_LENGTH = 64;

  /** The LIVE channel, the only one the Basetool reads. */
  static final String LIVE = "live";

  /** {@code <version>-<channel>.<change number>}. */
  private static final Pattern FORMAT =
      Pattern.compile("^\\d{1,4}(?:\\.\\d{1,6}){1,3}-([a-z]{1,16})\\.(\\d{1,18})$");

  /**
   * Parses scmdb's version text.
   *
   * @param text the text, or {@code null}
   * @return the version, or {@code null} when the text is not of the form
   */
  @Nullable
  static ScmdbVersion parse(@Nullable String text) {
    if (text == null || text.length() > MAX_LENGTH) {
      return null;
    }
    Matcher matcher = FORMAT.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    return new ScmdbVersion(text, matcher.group(1), Long.parseLong(matcher.group(2)));
  }

  /**
   * Names the corrections file scmdb publishes for this build.
   *
   * @return {@code cig_data_issues-<text>.json}
   */
  @NotNull
  String issuesFile() {
    return "cig_data_issues-" + text + ".json";
  }
}
