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

import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes {@code tradeRoutesEnabled} to every page that renders the layout, so the navigation shows
 * the pages of the route tool only while it is on (REQ-TRADE-168). Fails closed.
 */
@ControllerAdvice(annotations = UsesLayoutModel.class)
@RequiredArgsConstructor
public class TradeRouteNavigationAdvice {

  private final TradeRouteFeatureState featureState;
  private final FrontendAuthHelperService authHelper;

  /**
   * Whether the navigation shows the pages of the route tool. Only a member's page asks for the
   * switch, because the backend refuses its state read to everyone else.
   *
   * @param request the current request, whose handler decides whether a layout is rendered
   * @return {@code true} for a member on a rendered page while the route tool is on
   */
  @ModelAttribute("tradeRoutesEnabled")
  public boolean tradeRoutesEnabled(@NotNull HttpServletRequest request) {
    return LayoutContextLoader.needsLayoutModel(request)
        && authHelper.isMemberOrAbove()
        && featureState.enabled();
  }
}
