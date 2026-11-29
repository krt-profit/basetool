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

import de.greluc.krt.profit.basetool.frontend.catalogue.client.LoanerMatrixBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Admin-only page „Loaner-Matrix" in the master data: the reads and kept revisions of the RSI
 * loaner article, and "read now" (REQ-HANGAR-025, REQ-HANGAR-026).
 */
@Controller
@UsesLayoutModel
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class AdminLoanerMatrixPageController {

  /** The page's path. */
  static final String PATH = "/admin/loaner-matrix";

  /** The live-synced section of the tab „Revisionen". */
  static final String REVISIONS_FRAGMENT = "revisions";

  /** Reads the matrix and starts a read. */
  private final LoanerMatrixBackendClient loanerMatrixClient;

  /**
   * Renders the page, or only its tab „Revisionen" for a fragment swap (REQ-FE-002).
   *
   * @param fragment {@code "revisions"} to render only the tab's content
   * @param model Thymeleaf model
   * @return the page view, or its {@code revisions} fragment
   */
  @NotNull
  @GetMapping(PATH)
  public String page(@RequestParam(required = false) String fragment, Model model) {
    LoanerMatrixOverviewDto overview =
        SectionFallback.load(log, "loaner-revisions", loanerMatrixClient::overview, null);
    model.addAttribute("overviewAvailable", overview != null);
    model.addAttribute(
        "overview", Objects.requireNonNullElse(overview, LoanerMatrixOverviewDto.EMPTY));
    return REVISIONS_FRAGMENT.equals(fragment)
        ? "catalogue/admin/loaner-matrix :: revisions"
        : "catalogue/admin/loaner-matrix";
  }

  /**
   * Relays "read now" to the backend; a running sync answers {@code 409}, which the global handler
   * passes on.
   *
   * @return what the read came to
   */
  @NotNull
  @ResponseBody
  @PostMapping(value = PATH + "/read", headers = "X-Requested-With=XMLHttpRequest")
  public LoanerMatrixReadResultDto readNow() {
    return Objects.requireNonNull(
        loanerMatrixClient.readNow(), "the backend answers every read with its outcome");
  }
}
