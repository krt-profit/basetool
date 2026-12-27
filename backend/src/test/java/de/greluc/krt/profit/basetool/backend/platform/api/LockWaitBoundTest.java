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

package de.greluc.krt.profit.basetool.backend.platform.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * One bound covers all locks of a call, and the transaction's own setting comes back after them.
 */
@ExtendWith(MockitoExtension.class)
class LockWaitBoundTest {

  private static final Duration BOUND = Duration.ofMillis(1000);

  @Mock private JdbcTemplate jdbc;

  private final List<String> steps = new ArrayList<>();
  private LockWaitBound waitBound;

  @BeforeEach
  void setUp() {
    when(jdbc.queryForObject("SELECT current_setting('lock_timeout')", String.class))
        .thenReturn("20s");
    when(jdbc.queryForObject(
            eq("SELECT set_config('lock_timeout', ?, true)"), eq(String.class), anyString()))
        .thenAnswer(call -> {
          steps.add(call.getArgument(2));
          return call.getArgument(2);
        });
    waitBound = new LockWaitBound(jdbc);
  }

  @Test
  void theSecondLockGetsWhatTheFirstOneLeft_andTheOwnSettingComesBack() {
    waitBound.within(BOUND, () -> spend(Duration.ofMillis(300)), () -> steps.add("locked"));

    assertThat(steps).hasSize(4);
    assertThat(millis(steps.getFirst())).isBetween(900L, 1000L);
    assertThat(millis(steps.get(1))).isBetween(1L, 700L);
    assertThat(steps.subList(2, 4)).containsExactly("locked", "20s");
  }

  @Test
  void aBoundThatIsUsedUp_leavesTheShortestWait_andNeverAnUnboundedOne() {
    waitBound.within(
        Duration.ofMillis(100), () -> spend(Duration.ofMillis(150)), () -> steps.add("locked"));

    assertThat(steps).element(1).isEqualTo("1ms");
  }

  @Test
  void aLockThatIsNotGranted_endsTheCallThere() {
    assertThatThrownBy(() ->
            waitBound.within(
                BOUND,
                () -> {
                  throw new CannotAcquireLockException("timeout");
                },
                () -> steps.add("locked")))
        .isInstanceOf(CannotAcquireLockException.class);

    assertThat(steps).hasSize(1);
  }

  @Test
  void aLockThatReads_isBounded_andTheOwnSettingComesBack() {
    String read =
        waitBound.reading(
            BOUND,
            () -> {
              steps.add("locked");
              return "row";
            });

    assertThat(read).isEqualTo("row");
    assertThat(steps).containsExactly("1000ms", "locked", "20s");
  }

  @ParameterizedTest
  @CsvSource({"0, 1000ms", "700, 300ms", "950, 100ms", "5000, 100ms"})
  void aLockAfterOtherWaits_getsWhatTheTransactionLeft_butNeverLessThanAShortWait(
      long age, String expected) {
    when(jdbc.queryForObject(contains("transaction_timestamp()"), eq(Long.class))).thenReturn(age);

    String read =
        waitBound.readingSinceStart(
            BOUND,
            () -> {
              steps.add("locked");
              return "row";
            });

    assertThat(read).isEqualTo("row");
    assertThat(steps).containsExactly(expected, "locked", "20s");
  }

  @Test
  void aBoundForTheRestOfTheTransaction_isNotPutBack() {
    waitBound.within(BOUND, () -> steps.add("locked"));
    waitBound.untilTransactionEnds(Duration.ofMillis(500));

    assertThat(steps).element(1).isEqualTo("locked");
    assertThat(steps.subList(2, steps.size())).containsExactly("20s", "500ms");
  }

  private static void spend(Duration time) {
    long start = System.nanoTime();
    await()
        .pollInterval(Duration.ofMillis(10))
        .until(() -> System.nanoTime() - start >= time.toNanos());
  }

  private static long millis(String setting) {
    assertThat(setting).endsWith("ms");
    return Long.parseLong(setting.substring(0, setting.length() - 2));
  }
}
