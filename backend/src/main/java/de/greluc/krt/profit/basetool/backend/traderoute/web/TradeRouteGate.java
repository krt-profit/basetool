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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.traderoute.api.ClosesWithRouteTool;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSwitch;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Closes every endpoint of the route tool while its switch is off (REQ-TRADE-168). It knows them by
 * the module of their controller, whatever their path or subpackage, so a new one is closed without
 * naming it; only {@link AnswersWhileSwitchedOff} opens one. A controller of another module closes
 * with {@link ClosesWithRouteTool}.
 */
@Component
@RequiredArgsConstructor
public class TradeRouteGate implements HandlerInterceptor, WebMvcConfigurer {

  /** The module's root package with a trailing dot. */
  private static final String MODULE =
      ClassUtils.getPackageName(TradeRouteGate.class.getPackageName()) + ".";

  private final TradeRouteSwitch tool;

  /**
   * Registers this interceptor for every path.
   *
   * @param registry the registry
   */
  @Override
  public void addInterceptors(@NotNull InterceptorRegistry registry) {
    registry.addInterceptor(this);
  }

  /**
   * Refuses a closed endpoint of the route tool and lets every other handler run.
   *
   * @param request the request
   * @param response the response
   * @param handler the chosen handler
   * @return {@code true}
   * @throws TradeRouteProblemException with {@code TRADE_ROUTES_DISABLED} while the switch is off
   */
  @Override
  public boolean preHandle(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull Object handler) {
    if (handler instanceof HandlerMethod method && isGated(method.getBeanType())) {
      tool.requireEnabled();
    }
    return true;
  }

  /**
   * Whether a controller belongs to the route tool and closes with the switch.
   *
   * @param controller the controller's class
   * @return {@code true} when it answers only while the switch is on
   */
  static boolean isGated(@NotNull Class<?> controller) {
    return controller.isAnnotationPresent(ClosesWithRouteTool.class)
        || (controller.getName().startsWith(MODULE)
            && !controller.isAnnotationPresent(AnswersWhileSwitchedOff.class));
  }
}
