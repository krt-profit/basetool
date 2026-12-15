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

/** Parses scmdb's build names and names the corrections file of a build (REQ-P4K-097). */
class ScmdbVersionTest {

  @Test
  void aLiveVersion_isParsedIntoItsChannelAndChangeNumber() {
    assertThat(ScmdbVersion.parse("4.10.3-live.13220821"))
        .isEqualTo(new ScmdbVersion("4.10.3-live.13220821", "live", 13_220_821L));
  }

  @Test
  void anotherChannelAndAShortGameVersion_areParsedAsWritten() {
    assertThat(ScmdbVersion.parse("4.11-ptu.7"))
        .isEqualTo(new ScmdbVersion("4.11-ptu.7", "ptu", 7L));
  }

  @Test
  void aChangeNumberOfEighteenDigits_isParsed() {
    assertThat(ScmdbVersion.parse("4.10.3-live.123456789012345678"))
        .extracting(ScmdbVersion::changeNumber)
        .isEqualTo(123_456_789_012_345_678L);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "4.10.3-live",
        "4.10.3.13220821",
        "4.10.3-.13220821",
        "4.10.3-LIVE.13220821",
        "4.10.3-Live.13220821",
        "4.10.3-live.1322O821",
        "4.10.3-live.13220821a",
        "4.10.3-live.1234567890123456789",
        "live.13220821",
        "4-live.13220821",
        "4.10.3-live.13220821.json",
        " 4.10.3-live.13220821",
        "4.10.3-live.13220821\n",
        "4.10.3-live/13220821"
      })
  void aTextOfAnotherShape_isNoVersion(String text) {
    assertThat(ScmdbVersion.parse(text)).isNull();
  }

  @Test
  void aTextLongerThanTheStateKeeps_isNoVersion() {
    String text = "4.10.3-live." + "1".repeat(ScmdbVersion.MAX_LENGTH);

    assertThat(text).hasSizeGreaterThan(ScmdbVersion.MAX_LENGTH);
    assertThat(ScmdbVersion.parse(text)).isNull();
  }

  @Test
  void theIssuesFile_isNamedAfterTheVersionText() {
    assertThat(ScmdbTestSets.version("4.10.3-live.13220821").issuesFile())
        .isEqualTo("cig_data_issues-4.10.3-live.13220821.json");
  }
}
