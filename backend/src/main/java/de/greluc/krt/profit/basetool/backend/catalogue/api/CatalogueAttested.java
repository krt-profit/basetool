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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A stored catalogue value with the P4K origin attested for it (REQ-P4K-085).
 *
 * @param value the stored value, or {@code null}
 * @param origin the attested origin; {@link P4kValueOrigin#ENCRYPTED} when the import attested none
 *     or the column holds another value than the attested one
 * @param <T> the value's type
 */
public record CatalogueAttested<T>(@Nullable T value, @NotNull P4kValueOrigin origin) {

  /**
   * Tells whether the value is attested as coming from unencrypted game files only.
   *
   * @return {@code true} for {@link P4kValueOrigin#UNENCRYPTED}
   */
  public boolean unencrypted() {
    return origin == P4kValueOrigin.UNENCRYPTED;
  }
}
