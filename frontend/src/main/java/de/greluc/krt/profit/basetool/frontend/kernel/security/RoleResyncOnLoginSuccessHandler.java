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

package de.greluc.krt.profit.basetool.frontend.kernel.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * {@link AuthenticationSuccessHandler} decorator that makes the first request after a login read
 * the backend roles again, then delegates the navigation to the wrapped handler.
 *
 * <p>A login inside a session that already synced its roles, such as the second-factor step-up that
 * unlocks the Admin role (REQ-SEC-082), starts with the login-time authorities only; without this
 * the backend roles would return only after {@link BackendRoleSyncFilter}'s resync interval.
 */
@RequiredArgsConstructor
public class RoleResyncOnLoginSuccessHandler implements AuthenticationSuccessHandler {

  /** The success handler that performs the actual post-login navigation. */
  private final @NotNull AuthenticationSuccessHandler delegate;

  /**
   * Marks the session's backend roles as due for a resync, then delegates the navigation unchanged.
   *
   * @param request the current HTTP request, whose session carries the resync stamp
   * @param response the HTTP response the delegate may redirect
   * @param authentication the successful authentication
   * @throws IOException if the delegate fails to write the response
   * @throws ServletException if the delegate raises a servlet-layer exception
   */
  @Override
  public void onAuthenticationSuccess(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull Authentication authentication)
      throws IOException, ServletException {
    BackendRoleSyncFilter.forgetRoleSync(request.getSession(false));
    delegate.onAuthenticationSuccess(request, response, authentication);
  }
}
