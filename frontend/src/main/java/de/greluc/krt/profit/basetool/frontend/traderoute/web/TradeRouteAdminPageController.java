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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** The admin page „Handelsrouten": the switch of the route tool and its data jobs. */
@Controller
@UsesLayoutModel
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class TradeRouteAdminPageController {

  private final TradeRouteBackendClient tradeRoutes;

  /**
   * Renders the page (REQ-TRADE-167).
   *
   * @param model the model
   * @return the {@code traderoute/admin/trade-route-settings} view
   */
  @NotNull
  @GetMapping("/admin/trade-routes")
  public String settings(@NotNull Model model) {
    model.addAttribute("settings", tradeRoutes.settings());
    model.addAttribute("jobs", tradeRoutes.dataJobs());
    return "traderoute/admin/trade-route-settings";
  }
}
