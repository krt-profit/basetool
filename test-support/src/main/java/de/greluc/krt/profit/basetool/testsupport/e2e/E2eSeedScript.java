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

package de.greluc.krt.profit.basetool.testsupport.e2e;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Splits an E2E SQL seed script into the statements the stack's seeder executes one after another
 * in autocommit (REQ-OPS-067).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class E2eSeedScript {

  private static final String LINE_COMMENT = "--";

  private static final String STATEMENT_END = ";";

  /**
   * Returns the statements of a seed script: every line whose first non-blank characters are {@code
   * --} is dropped, the rest is cut at every {@code ;}, and blank pieces are dropped.
   *
   * <p>The cut knows no quoting, so a {@code ;} inside a literal or a dollar-quoted body splits the
   * statement there, on the stack as here.
   *
   * @param script the script's text
   * @return the stripped statements in script order
   */
  public static @NotNull @Unmodifiable List<String> statements(@NotNull String script) {
    String body =
        script
            .lines()
            .filter(line -> !line.strip().startsWith(LINE_COMMENT))
            .collect(Collectors.joining("\n"));
    return Arrays.stream(body.split(STATEMENT_END))
        .map(String::strip)
        .filter(statement -> !statement.isEmpty())
        .toList();
  }
}
