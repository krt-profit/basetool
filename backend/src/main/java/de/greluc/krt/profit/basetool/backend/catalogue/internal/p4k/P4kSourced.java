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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A value of the catalogue together with its origin (REQ-P4K-085).
 *
 * @param value the value, or {@code null} when the catalogue carries none
 * @param origin the value's origin; {@link P4kValueOrigin#ENCRYPTED} for an absent value
 * @param <T> the value type
 */
public record P4kSourced<T>(@Nullable T value, @NotNull P4kValueOrigin origin) {

  /**
   * Returns the absent value.
   *
   * @param <T> the value type
   * @return a value of {@code null} with the origin {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  public static <T> P4kSourced<T> absent() {
    return new P4kSourced<>(null, P4kValueOrigin.ENCRYPTED);
  }

  /**
   * Pairs a value with its origin.
   *
   * @param value the value, or {@code null}
   * @param origin the value's origin
   * @param <T> the value type
   * @return the value with its origin, the absent value for {@code null}
   */
  @NotNull
  public static <T> P4kSourced<T> of(@Nullable T value, @NotNull P4kValueOrigin origin) {
    return value == null ? absent() : new P4kSourced<>(value, origin);
  }
}
