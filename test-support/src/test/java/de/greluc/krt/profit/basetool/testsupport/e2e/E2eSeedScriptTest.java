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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Verifies how {@link E2eSeedScript} cuts a seed script into the statements the stack runs. */
class E2eSeedScriptTest {

  /** Each statement ends at its semicolon and loses the whitespace around it. */
  @Test
  void aScriptIsCutAtEverySemicolon() {
    String script =
        """
        INSERT INTO city (id) VALUES (1);

          UPDATE city SET name = 'a'
          WHERE id = 1;
        DELETE FROM city
        """;

    assertThat(E2eSeedScript.statements(script))
        .containsExactly(
            "INSERT INTO city (id) VALUES (1)",
            "UPDATE city SET name = 'a'\n  WHERE id = 1",
            "DELETE FROM city");
  }

  /** A line that starts with {@code --}, indented or not, is dropped before the cut. */
  @Test
  void aCommentLineIsDropped() {
    String script =
        """
        -- a heading; with a semicolon
        INSERT INTO city (id)
            -- an indented note
        VALUES (1);
        """;

    assertThat(E2eSeedScript.statements(script))
        .containsExactly("INSERT INTO city (id)\nVALUES (1)");
  }

  /** A comment after code on the same line stays, as the stack's seeder keeps it. */
  @Test
  void aTrailingCommentStaysWithItsLine() {
    assertThat(E2eSeedScript.statements("SELECT 1 -- one\n;")).containsExactly("SELECT 1 -- one");
  }

  /**
   * A semicolon inside a literal cuts the statement there, so a seed that holds one fails on the
   * stack and in the backend's check alike.
   */
  @Test
  void aSemicolonInsideALiteralCutsTheStatement() {
    assertThat(E2eSeedScript.statements("INSERT INTO city (name) VALUES ('a;b');"))
        .containsExactly("INSERT INTO city (name) VALUES ('a", "b')");
  }

  /** A script of comments and blank pieces holds no statement. */
  @Test
  void aScriptWithoutCodeHoldsNoStatement() {
    assertThat(E2eSeedScript.statements("-- only a note\n;\n  ;  \n")).isEmpty();
  }
}
