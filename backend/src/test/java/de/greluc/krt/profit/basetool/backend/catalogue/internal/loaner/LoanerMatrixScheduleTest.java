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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Places the weekly read from the last stored attempt (REQ-HANGAR-024). */
class LoanerMatrixScheduleTest {

  private static final Instant LAST_START = Instant.parse("2026-11-12T08:00:00Z");
  private static final Duration WEEK = Duration.ofDays(7);
  private static final Duration HALF_DAY = Duration.ofHours(12);

  private final LoanerMatrixSchedule schedule =
      new LoanerMatrixSchedule(new LoanerMatrixProperties("360003093114", WEEK, HALF_DAY, true));

  @Test
  void theRegularReadFallsSevenDaysAfterTheLastAttemptWithinTwelveHours() {
    Set<Instant> instants = new HashSet<>();
    IntStream.range(0, 200)
        .forEach(_ -> {
          Instant next = schedule.regularNext(attempt(UUID.randomUUID(), LAST_START));
          assertThat(next)
              .isBetween(
                  LAST_START.plus(WEEK).minus(HALF_DAY), LAST_START.plus(WEEK).plus(HALF_DAY));
          instants.add(next);
        });

    assertThat(instants).hasSizeGreaterThan(150);
  }

  @Test
  void theSameAttemptAlwaysGivesTheSameInstantSoARestartNeitherMovesNorSkipsARead() {
    UUID id = UUID.fromString("0b0e6f1e-6d7b-4f6c-9d43-6c1f3ad7b0a1");
    LoanerMatrixSchedule afterRestart =
        new LoanerMatrixSchedule(new LoanerMatrixProperties("360003093114", WEEK, HALF_DAY, true));

    assertThat(afterRestart.regularNext(attempt(id, LAST_START)))
        .isEqualTo(schedule.regularNext(attempt(id, LAST_START)));
  }

  @Test
  void withoutSpreadTheReadFallsExactlyOneIntervalLater() {
    LoanerMatrixSchedule exact =
        new LoanerMatrixSchedule(
            new LoanerMatrixProperties("360003093114", WEEK, Duration.ZERO, true));

    assertThat(exact.regularNext(attempt(UUID.randomUUID(), LAST_START)))
        .isEqualTo(LAST_START.plus(WEEK));
  }

  @Test
  void whileTheRegularInstantIsAheadTheTriggerAnswersIt() {
    AttemptSchedule.LastAttempt last = attempt(UUID.randomUUID(), LAST_START);
    Instant now = LAST_START.plus(Duration.ofDays(2));

    assertThat(schedule.nextRead(last, now, fixed(0))).isEqualTo(schedule.regularNext(last));
    assertThat(schedule.due(last, now)).isFalse();
  }

  @Test
  void afterDowntimeTheFirstReadFallsFiveToSixtyMinutesAfterTheStart() {
    AttemptSchedule.LastAttempt last = attempt(UUID.randomUUID(), LAST_START);
    Instant now = LAST_START.plus(Duration.ofDays(9));

    assertThat(schedule.nextRead(last, now, lowest())).isEqualTo(now.plus(Duration.ofMinutes(5)));
    assertThat(schedule.nextRead(last, now, highest())).isEqualTo(now.plus(Duration.ofMinutes(60)));
    assertThat(schedule.due(last, now)).isTrue();
  }

  @Test
  void withoutAnyAttemptTheFirstReadFallsFiveToSixtyMinutesAfterTheStart() {
    Instant now = Instant.parse("2026-11-25T10:00:00Z");

    assertThat(schedule.nextRead(null, now, lowest())).isEqualTo(now.plus(Duration.ofMinutes(5)));
    assertThat(schedule.nextRead(null, now, highest())).isEqualTo(now.plus(Duration.ofMinutes(60)));
    assertThat(schedule.due(null, now)).isTrue();
  }

  @Test
  void aReadNowMovesTheNextRegularReadAWeekPastIt() {
    AttemptSchedule.LastAttempt readNow =
        attempt(UUID.randomUUID(), LAST_START.plus(Duration.ofDays(6)));

    assertThat(schedule.due(readNow, LAST_START.plus(WEEK).plus(HALF_DAY))).isFalse();
    assertThat(schedule.regularNext(readNow))
        .isAfter(readNow.startedAt().plus(WEEK).minus(HALF_DAY));
  }

  @Test
  void theRegularInstantItselfIsDue() {
    AttemptSchedule.LastAttempt last = attempt(UUID.randomUUID(), LAST_START);

    assertThat(schedule.due(last, schedule.regularNext(last))).isTrue();
  }

  private static AttemptSchedule.LastAttempt attempt(UUID id, Instant startedAt) {
    return new AttemptSchedule.LastAttempt(id, startedAt);
  }

  private static RandomGenerator lowest() {
    return new RandomGenerator() {
      @Override
      public long nextLong() {
        return 0;
      }

      @Override
      public long nextLong(long origin, long bound) {
        return origin;
      }
    };
  }

  private static RandomGenerator highest() {
    return new RandomGenerator() {
      @Override
      public long nextLong() {
        return 0;
      }

      @Override
      public long nextLong(long origin, long bound) {
        return bound - 1;
      }
    };
  }

  private static RandomGenerator fixed(long value) {
    return () -> value;
  }
}
