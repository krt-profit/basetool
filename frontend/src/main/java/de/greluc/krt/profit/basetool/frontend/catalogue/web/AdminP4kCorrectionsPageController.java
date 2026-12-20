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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The {@code /admin/p4k-corrections} page of the catalogue curator (REQ-P4K-108): the corrections
 * list with its form and the scmdb panel, whose scripts write through {@link
 * AdminP4kCorrectionRelayController} and {@link AdminP4kScmdbRelayController}. Needs {@code
 * CATALOGUE_CORRECT} or Admin.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/admin/p4k-corrections")
@PreAuthorize(Roles.CAN_CORRECT_CATALOGUE)
public class AdminP4kCorrectionsPageController {

  /**
   * Renders the corrections page and exposes the proxy base URL to its script.
   *
   * @param model Thymeleaf model
   * @return the {@code catalogue/admin/p4k-corrections} view name
   */
  @NotNull
  @GetMapping
  public String view(@NotNull Model model) {
    model.addAttribute("pageUrl", "/admin/p4k-corrections");
    return "catalogue/admin/p4k-corrections";
  }
}
