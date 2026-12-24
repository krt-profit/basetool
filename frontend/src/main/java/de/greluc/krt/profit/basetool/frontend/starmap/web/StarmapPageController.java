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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The starmap page ({@code /starmap}, REQ-MAP-035). It renders the frame; its script loads the
 * systems from {@link StarmapDataController}.
 */
@Controller
@UsesLayoutModel
@RequestMapping(StarmapPageController.PAGE)
@PreAuthorize("isAuthenticated()")
public class StarmapPageController {

  /** The page's path, also the base of its reads. */
  static final String PAGE = "/starmap";

  /**
   * Renders the page.
   *
   * @return {@code starmap/starmap}
   */
  @NotNull
  @GetMapping
  public String page() {
    return "starmap/starmap";
  }
}
