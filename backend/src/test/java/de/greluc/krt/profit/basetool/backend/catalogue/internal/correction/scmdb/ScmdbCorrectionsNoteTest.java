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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** An scmdb note becomes a correction's English reason on one bounded line (REQ-P4K-098). */
class ScmdbCorrectionsNoteTest {

  @Test
  void whitespaceOfAnyKind_collapsesOntoOneLine() {
    assertThat(ScmdbCorrections.note("  The first part.\n\n  The second\tpart.\r\nEnd.  "))
        .isEqualTo("The first part. The second part. End.");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\n\t\r\n"})
  void noNoteOrABlankNote_isNoReason(String note) {
    assertThat(ScmdbCorrections.note(note)).isNull();
  }

  @Test
  void aNoteOfTheLongestLength_isKeptWhole() {
    String note = "a".repeat(ScmdbCorrections.MAX_NOTE_LENGTH);

    assertThat(ScmdbCorrections.note(note)).isEqualTo(note);
  }

  @Test
  void aLongerNote_isCutToTheLongestLength() {
    String note = "b".repeat(ScmdbCorrections.MAX_NOTE_LENGTH) + "cut off";

    assertThat(ScmdbCorrections.note(note))
        .hasSize(ScmdbCorrections.MAX_NOTE_LENGTH)
        .isEqualTo("b".repeat(ScmdbCorrections.MAX_NOTE_LENGTH));
  }

  @Test
  void aCutThroughASurrogatePair_dropsTheWholeCharacter() {
    String note = "e".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 1) + "\uD83D\uDE80 rest";

    assertThat(ScmdbCorrections.note(note))
        .isEqualTo("e".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 1));
  }

  @Test
  void aCutAfterASpace_endsWithoutIt() {
    String note = "f".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 1) + " g";

    assertThat(ScmdbCorrections.note(note))
        .isEqualTo("f".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 1));
  }

  @Test
  void theLengthIsMeasured_afterTheWhitespaceCollapsed() {
    String note = "c".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 2) + "\n\n\n\nd";

    assertThat(ScmdbCorrections.note(note))
        .isEqualTo("c".repeat(ScmdbCorrections.MAX_NOTE_LENGTH - 2) + " d");
  }
}
