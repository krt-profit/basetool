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

package de.greluc.krt.profit.basetool.frontend.kernel.layout;

import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.Ordered;

/**
 * A fragment a domain puts below the navigation of the page header (REQ-FE-033). Every bean of this
 * type is drawn by {@link HeaderSlots}, the lowest {@link Ordered} value first.
 */
public interface HeaderSlot extends Ordered {

  /**
   * The fragment, which brings its own stylesheet and scripts. It names no local variable like one
   * of the page's model: a fragment that fails inside a block leaves the block's variables to the
   * rest of the page.
   *
   * @return its view name, {@code template :: fragment}
   */
  @NotNull
  String fragment();

  /**
   * Decides whether a page shows the fragment, from the page's model alone.
   *
   * @param page reads an attribute of the page's model by name, {@code null} when it has none
   * @return {@code true} when the page shows the fragment
   */
  boolean shownOn(@NotNull Function<String, Object> page);
}
