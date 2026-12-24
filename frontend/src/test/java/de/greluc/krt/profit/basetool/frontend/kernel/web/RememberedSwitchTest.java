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

/** Unit tests of {@link RememberedSwitch}: what it remembers and what stays unknown. */
class RememberedSwitchTest {

  private final Deque<Supplier<Boolean>> answers = new ArrayDeque<>();

  private long now = Long.MAX_VALUE - 5;

  private final RememberedSwitch surface =
      new RememberedSwitch("test", () -> answers.removeFirst().get(), () -> now);

  @Test
  void aStoredAnswerIsReadOnce() {
    answers.add(() -> true);

    assertThat(surface.isOn()).isTrue();
    assertThat(surface.isOff()).isFalse();
    assertThat(answers).isEmpty();
  }

  @Test
  void anOffAnswerIsRememberedToo() {
    answers.add(() -> false);

    assertThat(surface.isOff()).isTrue();
    assertThat(surface.isOn()).isFalse();
  }

  @Test
  void aFailedReadIsNeitherOnNorOffAndIsAskedAgain() {
    Supplier<Boolean> down =
        () -> {
          throw new IllegalStateException("down");
        };
    answers.add(down);
    answers.add(down);
    answers.add(() -> false);

    assertThat(surface.isOn()).isFalse();
    assertThat(surface.isOff()).isFalse();
    assertThat(surface.isOff()).isTrue();
  }

  @Test
  void anEmptyAnswerIsNeitherOnNorOffAndIsAskedAgain() {
    answers.add(() -> null);
    answers.add(() -> null);
    answers.add(() -> true);

    assertThat(surface.isOff()).isFalse();
    assertThat(surface.isOn()).isFalse();
    assertThat(surface.isOn()).isTrue();
  }

  @Test
  void evictingAsksAgain() {
    answers.add(() -> true);
    answers.add(() -> false);

    assertThat(surface.isOn()).isTrue();
    surface.evict();
    assertThat(surface.isOn()).isFalse();
  }

  @Test
  void aLostSessionPropagates() {
    answers.add(() -> {
      throw new ReauthenticationRequiredException("test", null);
    });

    assertThatThrownBy(surface::isOn).isInstanceOf(ReauthenticationRequiredException.class);
  }

  @Test
  void anAnswerIsKeptForThirtySecondsAndThenAskedAgain() {
    answers.add(() -> true);
    answers.add(() -> false);
    assertThat(surface.isOn()).isTrue();

    now += Duration.ofSeconds(30).toNanos() - 1;
    assertThat(surface.isOn()).isTrue();

    now += 1;
    assertThat(surface.isOn()).isFalse();
    assertThat(answers).isEmpty();
  }

  @Test
  void anAnswerReadBeforeAnEvictionIsNotRememberedAfterIt() {
    answers.add(() -> {
      surface.evict();
      return false;
    });
    answers.add(() -> true);

    assertThat(surface.isOff()).isTrue();
    assertThat(surface.isOn()).isTrue();
  }
}
