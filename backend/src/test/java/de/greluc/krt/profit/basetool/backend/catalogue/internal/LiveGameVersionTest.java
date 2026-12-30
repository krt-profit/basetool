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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Which price rows are from before the patch (REQ-TRADE-199): the last run that named 4.10.3 ran at
 * 08:00, the patch came at 10:00, and the first run that named 5.0.0 ran at 14:00.
 */
class LiveGameVersionTest {

  private static final LiveGameVersion LIVE = new LiveGameVersion("5.0.0", at("14:00"));

  @ParameterizedTest(name = "{0}: {1} reported at {2}")
  @CsvSource({
    "read since the patch, 5.0.0, 11:00, false",
    "reported before the last run of the old version, 4.10.3, 07:00, true",
    "reported between that run and the patch, 4.10.3, 09:00, true",
    "reported since the patch but not read, 4.10.3, 11:00, true",
    "reported since the first run of the live version, 4.10.3, 15:00, false",
    "never read and reported before that run, , 11:00, true",
    "never read and reported since that run, , 15:00, false",
    "without a report time, 4.10.3, , true"
  })
  @DisplayName("a row is current with the live version or a report since it was seen")
  void aRowIsCurrentWithTheLiveVersionOrALaterReport(
      String row, @Nullable String version, @Nullable String reported, boolean before) {
    assertThat(LIVE.outdates(version, reported == null ? null : at(reported)))
        .as(row)
        .isEqualTo(before);
  }

  @Test
  @DisplayName("before the first run nothing is from before a patch")
  void beforeTheFirstRunNothingIsOutdated() {
    assertThat(LiveGameVersion.UNKNOWN.outdates("4.10.3", at("07:00"))).isFalse();
    assertThat(LiveGameVersion.UNKNOWN.outdates(null, null)).isFalse();
  }

  private static Instant at(String time) {
    return Instant.parse("2954-06-15T" + time + ":00Z");
  }
}
