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

import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The backend's switch of one surface, remembered for a short while, because the sidebar asks on
 * every page. A failed or empty read leaves the switch unknown and is not remembered, so a member
 * the backend refuses never hides the surface from everyone else. A session gate's refusal is such
 * a failure, because the sidebar also renders on the pages a gate leaves open; only a lost session
 * propagates (ADR-0385).
 */
@Slf4j
@RequiredArgsConstructor
public final class RememberedSwitch {

  /** How long a successful answer is kept. */
  public static final Duration TTL = Duration.ofSeconds(30);

  /** The surface's constant name for the log line. */
  private final String surface;

  /** Reads the switch from the backend; {@code null} when the answer had no body. */
  private final Supplier<@Nullable Boolean> backend;

  private volatile Remembered remembered;

  /**
   * Whether the backend says the surface is on.
   *
   * @return {@code true} while it is on; {@code false} while it is off or unknown
   */
  public boolean isOn() {
    return Boolean.TRUE.equals(state());
  }

  /**
   * Whether the backend says the surface is off.
   *
   * @return {@code true} while it is off; {@code false} while it is on or unknown
   */
  public boolean isOff() {
    return Boolean.FALSE.equals(state());
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    remembered = null;
  }

  private @Nullable Boolean state() {
    Remembered current = remembered;
    if (current != null && current.until().isAfter(Instant.now())) {
      return current.on();
    }
    Boolean on;
    try {
      on = backend.get();
    } catch (RuntimeException e) {
      SectionFallback.rethrowIfReauthenticationRequired(e);
      log.debug("Switch of {} unavailable: {}", surface, e.getMessage());
      return null;
    }
    if (on != null) {
      remembered = new Remembered(on, Instant.now().plus(TTL));
    }
    return on;
  }

  private record Remembered(@NotNull Boolean on, @NotNull Instant until) {}
}
