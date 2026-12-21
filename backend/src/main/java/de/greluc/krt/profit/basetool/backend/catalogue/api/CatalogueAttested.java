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

import java.util.function.Function;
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
   * Reads a column's stored value with its attested origin, fail-closed.
   *
   * @param origins the row's attestations
   * @param column the column name
   * @param stored the stored value; an entity's id counts as the entity
   * @param <T> the value's type
   * @return the value with its origin, {@link P4kValueOrigin#ENCRYPTED} when none is attested
   */
  @NotNull
  public static <T> CatalogueAttested<T> of(
      @NotNull P4kValueOrigins origins, @NotNull String column, @Nullable T stored) {
    P4kValueOrigin origin = origins.originOf(column, stored);
    return new CatalogueAttested<>(stored, origin == null ? P4kValueOrigin.ENCRYPTED : origin);
  }

  /**
   * Tells whether the value is attested as coming from unencrypted game files only.
   *
   * @return {@code true} for {@link P4kValueOrigin#UNENCRYPTED}
   */
  public boolean unencrypted() {
    return origin == P4kValueOrigin.UNENCRYPTED;
  }

  /**
   * Returns the value only when it is attested as coming from unencrypted game files only.
   *
   * @return the value, or {@code null} for any other origin
   */
  @Nullable
  public T unencryptedValue() {
    return unencrypted() ? value : null;
  }

  /**
   * Maps the value and keeps its origin; an absent value stays absent.
   *
   * @param mapper maps a present value
   * @param <R> the mapped type
   * @return the mapped value with the same origin
   */
  @NotNull
  public <R> CatalogueAttested<R> map(@NotNull Function<? super T, ? extends R> mapper) {
    return new CatalogueAttested<>(value == null ? null : mapper.apply(value), origin);
  }
}
