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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link RememberedAnswer}: what it remembers, for how long, and what fails. */
class RememberedAnswerTest {

  private static final IllegalStateException DOWN = new IllegalStateException("down");

  private final Deque<Supplier<String>> answers = new ArrayDeque<>();

  /** Close to the overflow of the monotonic clock, which an age must survive. */
  private long now = Long.MAX_VALUE - 5;

  private final RememberedAnswer<String> answer =
      new RememberedAnswer<>("test", () -> answers.removeFirst().get(), () -> now);

  @Test
  void anAnswerIsKeptForThirtySecondsAndThenAskedAgain() {
    backendAnswers("first");
    backendAnswers("second");
    assertThat(answer.current()).isEqualTo("first");

    now += Duration.ofSeconds(30).toNanos() - 1;
    assertThat(answer.current()).isEqualTo("first");
    assertThat(answer.read()).isEqualTo("first");

    now += 1;
    assertThat(answer.current()).isEqualTo("second");
  }

  @Test
  void evictingAsksAgain() {
    backendAnswers("first");
    backendAnswers("second");
    assertThat(answer.current()).isEqualTo("first");

    answer.evict();

    assertThat(answer.current()).isEqualTo("second");
  }

  @Test
  void anAnswerReadBeforeAnEvictionIsNotRememberedAfterIt() {
    answers.add(() -> {
      answer.evict();
      return "stale";
    });
    backendAnswers("fresh");

    assertThat(answer.current()).isEqualTo("stale");
    assertThat(answer.current()).isEqualTo("fresh");
  }

  @Test
  void aFailedReadIsUnknownAndAskedAgain() {
    backendFails(DOWN);
    backendAnswers("back");

    assertThat(answer.current()).isNull();
    assertThat(answer.current()).isEqualTo("back");
  }

  @Test
  void anEmptyReadIsUnknownAndAskedAgain() {
    backendAnswers(null);
    backendAnswers(null);
    backendAnswers("filled");

    assertThat(answer.current()).isNull();
    assertThat(answer.read()).isNull();
    assertThat(answer.current()).isEqualTo("filled");
  }

  @Test
  void readLetsAFailureThroughAndDoesNotRememberIt() {
    backendFails(DOWN);
    backendAnswers("back");

    assertThatThrownBy(answer::read).isSameAs(DOWN);
    assertThat(answer.read()).isEqualTo("back");
  }

  @Test
  void aLostSessionPropagatesFromBoth() {
    ReauthenticationRequiredException lost = new ReauthenticationRequiredException("test", null);
    backendFails(lost);
    backendFails(lost);

    assertThatThrownBy(answer::current).isSameAs(lost);
    assertThatThrownBy(answer::read).isSameAs(lost);
  }

  private void backendAnswers(String value) {
    answers.add(() -> value);
  }

  private void backendFails(RuntimeException failure) {
    answers.add(() -> {
      throw failure;
    });
  }
}
