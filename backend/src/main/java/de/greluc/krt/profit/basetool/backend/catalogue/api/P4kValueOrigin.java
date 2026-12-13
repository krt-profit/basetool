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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whether a value of the P4K catalogue comes from unencrypted game files only, as p4kx marks it per
 * value with {@code containsEncryptedSource} (REQ-P4K-085, ADR-0448).
 */
public enum P4kValueOrigin {

  /** Every source of the value is unencrypted ({@code containsEncryptedSource: false}). */
  UNENCRYPTED,

  /**
   * A source of the value is encrypted, or p4kx cannot prove otherwise ({@code true}, {@code null}
   * or no marker).
   */
  ENCRYPTED;

  /**
   * Reads p4kx's marker fail-closed.
   *
   * @param containsEncryptedSource the marker, {@code null} when p4kx cannot prove it or states
   *     none
   * @return {@link #UNENCRYPTED} for {@code false} only, else {@link #ENCRYPTED}
   */
  @NotNull
  public static P4kValueOrigin ofMarker(@Nullable Boolean containsEncryptedSource) {
    return Boolean.FALSE.equals(containsEncryptedSource) ? UNENCRYPTED : ENCRYPTED;
  }

  /**
   * Returns the origin of a value built from this one's value and another's.
   *
   * @param other the other value's origin
   * @return {@link #UNENCRYPTED} when both are, else {@link #ENCRYPTED}
   */
  @NotNull
  @Contract(pure = true)
  public P4kValueOrigin and(@NotNull P4kValueOrigin other) {
    return this == UNENCRYPTED && other == UNENCRYPTED ? UNENCRYPTED : ENCRYPTED;
  }
}
