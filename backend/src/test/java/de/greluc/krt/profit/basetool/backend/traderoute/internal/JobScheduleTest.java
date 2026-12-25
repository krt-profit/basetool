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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The schedule of a data job as the admin page and the metrics read it (REQ-TRADE-177). */
class JobScheduleTest {

  private static final Instant NOW = Instant.parse("2954-06-15T03:40:00Z");

  @ParameterizedTest
  @CsvSource({
    "0 40 3 * * *, true, P1D",
    "0 0 */6 * * *, true, PT6H",
    "0 0 4 * * MON, true, P7D",
    "0 0 0 31 2 *, true, PT0S",
    "-, false, PT0S"
  })
  void theCronSaysWhetherTheJobRunsAndHowOften(String cron, boolean on, Duration interval) {
    JobSchedule schedule = new JobSchedule(cron);

    assertThat(schedule.isOn()).isEqualTo(on);
    assertThat(schedule.interval(NOW)).isEqualTo(interval);
  }
}
