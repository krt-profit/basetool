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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintAliasReviewBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasReviewRow;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Catalogue administrators' queue for proposed global blueprint import aliases. */
@Controller
@UsesLayoutModel
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@RequestMapping("/admin/blueprint-alias-reviews")
@RequiredArgsConstructor
public class AdminBlueprintAliasReviewController {

  private static final int PAGE_SIZE = 25;

  private final BlueprintAliasReviewBackendClient reviews;

  /**
   * Renders the pending proposals and their support counts.
   *
   * @param page zero-based queue page
   * @param fragment results for the list alone
   * @param model review page and pagination
   * @return the queue page or its results fragment
   */
  @GetMapping
  @NotNull
  public String queue(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(required = false) String fragment,
      @NotNull Model model) {
    PageResponse<BlueprintAliasReviewRow> result = reviews.pending(Math.max(page, 0), PAGE_SIZE);
    if (result != null && result.totalPages() > 0 && result.page() >= result.totalPages()) {
      result = reviews.pending(result.totalPages() - 1, PAGE_SIZE);
    }
    model.addAttribute("reviews", PageResponse.contentOf(result));
    model.addAttribute("total", PageResponse.totalOf(result));
    model.addAttribute("page", result == null ? 0 : result.page());
    model.addAttribute("pages", result == null ? 0 : result.totalPages());
    return "results".equals(fragment)
        ? "blueprint/admin/alias-reviews :: results"
        : "blueprint/admin/alias-reviews";
  }
}
