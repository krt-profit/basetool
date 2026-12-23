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

import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.web.util.UriUtils;

/**
 * Builds the address of a filtered list that its paging links extend: the list's path with one
 * query parameter per active filter. Each value is encoded in full, so the address reads back as
 * the value that went in, {@code +}, {@code &}, {@code %} and {@code #} included.
 */
public final class ListAddress {

  /** The path and the parameters added so far. */
  private final StringBuilder address;

  /** Whether the address holds a parameter already. */
  private boolean filtered;

  private ListAddress(@NotNull String path) {
    this.address = new StringBuilder(path);
  }

  /**
   * Starts the address of an unfiltered list.
   *
   * @param path the list's path, without a query
   * @return the address, to be extended by the filters
   */
  @Contract("_ -> new")
  public static @NotNull ListAddress of(@NotNull String path) {
    return new ListAddress(path);
  }

  /**
   * Adds a filter.
   *
   * @param name the parameter's name, which needs no encoding
   * @param value the filter's value, written by its {@code toString()}; {@code null} adds nothing
   * @return this address
   */
  @Contract("_, _ -> this")
  public @NotNull ListAddress with(@NotNull String name, @Nullable Object value) {
    if (value != null) {
      address
          .append(filtered ? '&' : '?')
          .append(name)
          .append('=')
          .append(UriUtils.encode(value.toString(), StandardCharsets.UTF_8));
      filtered = true;
    }
    return this;
  }

  /**
   * Returns the address with the filters added so far.
   *
   * @return the encoded address, without paging parameters
   */
  @Override
  public @NotNull String toString() {
    return address.toString();
  }
}
