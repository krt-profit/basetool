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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Covers the drawn codes: the whole alphabet on every position, no repetition (REQ-TRADE-088). */
class ShareCodeGeneratorTest {

  private static final int DRAWS = 5_000;

  @Test
  void drawnCodes_areDistinct_andUseTheWholeAlphabetOnEveryPosition() {
    ShareCodeGenerator generator = new ShareCodeGenerator();

    List<String> codes =
        Stream.generate(generator::draw).limit(DRAWS).map(ShareCode::value).toList();

    assertThat(codes).doesNotHaveDuplicates();
    for (int position = 0; position < ShareCode.LENGTH; position++) {
      int at = position;
      assertThat(codes.stream().map(code -> code.charAt(at)).collect(Collectors.toSet()))
          .as("characters on position %d", position)
          .hasSize(ShareCode.ALPHABET.length());
    }
  }
}
