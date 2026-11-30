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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.AppBuildId;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sends the running build's opaque identifier ({@link AppBuildId}) with every answer, page,
 * fragment, JSON and static file alike, so an open page that was rendered by another build offers a
 * reload (REQ-FE-042).
 */
@Component
public class AppBuildHeaderFilter extends OncePerRequestFilter {

  /** The response header naming the running build; {@code krt-app-version.js} reads it. */
  static final String HEADER = "X-Basetool-Build";

  /** The identifier every answer carries, derived once from the build info. */
  private final String buildId;

  /**
   * Derives the identifier the filter sends.
   *
   * @param buildProperties the build info; empty when the context has none
   */
  public AppBuildHeaderFilter(@NotNull Optional<BuildProperties> buildProperties) {
    this.buildId = AppBuildId.of(buildProperties.orElse(null));
  }

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    response.setHeader(HEADER, buildId);
    filterChain.doFilter(request, response);
  }
}
