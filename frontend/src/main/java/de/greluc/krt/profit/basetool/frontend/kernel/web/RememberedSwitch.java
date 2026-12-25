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

import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The backend's switch of one surface as a {@link RememberedAnswer}: on, off or unknown. */
public final class RememberedSwitch {

  private final RememberedAnswer<Boolean> answer;

  /**
   * Creates a switch nobody asked for yet.
   *
   * @param surface the surface's constant name for the log line
   * @param backend reads the switch from the backend; {@code null} when the answer had no body
   */
  public RememberedSwitch(@NotNull String surface, @NotNull Supplier<@Nullable Boolean> backend) {
    answer = new RememberedAnswer<>(surface, backend);
  }

  RememberedSwitch(
      @NotNull String surface,
      @NotNull Supplier<@Nullable Boolean> backend,
      @NotNull LongSupplier nanoClock) {
    answer = new RememberedAnswer<>(surface, backend, nanoClock);
  }

  /**
   * Whether the backend says the surface is on.
   *
   * @return {@code true} while it is on; {@code false} while it is off or unknown
   */
  public boolean isOn() {
    return Boolean.TRUE.equals(answer.current());
  }

  /**
   * Whether the backend says the surface is off.
   *
   * @return {@code true} while it is off; {@code false} while it is on or unknown
   */
  public boolean isOff() {
    return Boolean.FALSE.equals(answer.current());
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    answer.evict();
  }
}
