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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link RememberedSwitch}: only a stored yes is on. */
class RememberedSwitchTest {

  private final Deque<Supplier<Boolean>> answers = new ArrayDeque<>();

  private final RememberedSwitch surface =
      new RememberedSwitch("test", () -> answers.removeFirst().get());

  @Test
  void aStoredYesIsOn() {
    answers.add(() -> true);

    assertThat(surface.isOn()).isTrue();
  }

  @Test
  void aStoredNoIsNotOn() {
    answers.add(() -> false);

    assertThat(surface.isOn()).isFalse();
  }

  @Test
  void anUnknownSwitchIsNotOn() {
    answers.add(() -> null);
    answers.add(() -> {
      throw new IllegalStateException("down");
    });

    assertThat(surface.isOn()).isFalse();
    assertThat(surface.isOn()).isFalse();
  }

  @Test
  void evictingAsksAgain() {
    answers.add(() -> true);
    answers.add(() -> false);

    assertThat(surface.isOn()).isTrue();
    surface.evict();
    assertThat(surface.isOn()).isFalse();
  }
}
