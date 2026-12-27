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
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Tells every page that renders the layout whether the route tool is on, so the navigation and the
 * bar of a running flight show only then (REQ-TRADE-161, REQ-TRADE-168). Fails closed.
 */
@ControllerAdvice(annotations = UsesLayoutModel.class)
@RequiredArgsConstructor
public class TradeRouteNavigationAdvice {

  /** The model attribute with the live-sync room of a member who may fly. */
  static final String FLIGHT_TOPIC = "flightTopic";

  private final TradeRouteFeatureState featureState;
  private final FrontendAuthHelperService authHelper;

  /**
   * Exposes {@code tradeRoutesEnabled}, {@code true} for a member on a rendered page while the tool
   * is on, and {@code flightTopic}, the live-sync room of the member's flight, else {@code null}.
   * Only the roles the backend's state read admits ask for the switch.
   *
   * @param request the current request, whose handler decides whether a layout is rendered
   * @param principal the signed-in member
   * @param model the model of the page
   */
  @ModelAttribute
  public void exposeTradeRoutes(
      @NotNull HttpServletRequest request,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @NotNull Model model) {
    boolean enabled =
        LayoutContextLoader.needsLayoutModel(request)
            && authHelper.isKrtMemberOrAdmin()
            && featureState.enabled();
    model.addAttribute("tradeRoutesEnabled", enabled);
    model.addAttribute(FLIGHT_TOPIC, enabled ? flightTopic(principal) : null);
  }

  private static @Nullable String flightTopic(@Nullable OidcUser principal) {
    String memberId = CurrentUser.userIdText(principal);
    return memberId == null ? null : LiveSyncTopicClass.TRADE_ROUTES_OWN.topic(memberId);
  }
}
