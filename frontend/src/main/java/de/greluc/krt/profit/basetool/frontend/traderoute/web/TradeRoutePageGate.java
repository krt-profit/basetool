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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Closes every page and proxy of the route tool while its switch is off (REQ-TRADE-168). It knows
 * them by the domain package of their controller, so a new one is closed without naming it; only
 * {@link AnswersWhileSwitchedOff} opens one.
 *
 * <p>A switch that is neither remembered nor readable is an outage: the backend's failure goes to
 * the error handler, so no page claims that the tool is switched off.
 */
@Component
@RequiredArgsConstructor
public class TradeRoutePageGate implements HandlerInterceptor, WebMvcConfigurer {

  /** The problem code the backend's gate answers with. */
  static final String TRADE_ROUTES_DISABLED = "TRADE_ROUTES_DISABLED";

  /** The domain's root package with a trailing dot. */
  private static final String DOMAIN =
      ClassUtils.getPackageName(TradeRoutePageGate.class.getPackageName()) + ".";

  private final TradeRouteFeatureState tool;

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
   * Refuses a closed handler of the route tool and lets every other handler run.
   *
   * @param request the request
   * @param response the response
   * @param handler the chosen handler
   * @return {@code true}
   * @throws BackendServiceException with {@code TRADE_ROUTES_DISABLED} while the switch is off, or
   *     with the backend's failure while nobody knows the switch
   */
  @Override
  public boolean preHandle(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull Object handler) {
    if (handler instanceof HandlerMethod method && isGated(method.getBeanType()) && !tool.isOn()) {
      throw new BackendServiceException(
          "The route tool is switched off",
          null,
          HttpStatus.NOT_FOUND.value(),
          TRADE_ROUTES_DISABLED,
          null,
          List.of(),
          null);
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
    return controller.getName().startsWith(DOMAIN)
        && !controller.isAnnotationPresent(AnswersWhileSwitchedOff.class);
  }
}
