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

package de.greluc.krt.profit.basetool.backend.platform.api;

import java.time.Duration;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * A request budget of its own that a module gives one of its operations (REQ-SEC-033). A module
 * contributes it as a bean; the operation then spends from it and not from the write budget.
 *
 * @param bucket the fixed {@code bucket} metric label
 * @param method the operation's method
 * @param path the operation's path
 * @param requests how many requests one account may send within the period
 * @param period the period
 */
public record SubjectBudget(
    @NotNull String bucket,
    @NotNull HttpMethod method,
    @NotNull PathPattern path,
    int requests,
    @NotNull Duration period) {

  /**
   * Gives an operation a budget per minute.
   *
   * @param bucket the fixed {@code bucket} metric label
   * @param method the operation's method
   * @param path the pattern of the operation's path
   * @param requests how many requests one account may send within a minute
   * @return the budget
   */
  @NotNull
  public static SubjectBudget perMinute(
      @NotNull String bucket, @NotNull HttpMethod method, @NotNull String path, int requests) {
    return new SubjectBudget(
        bucket,
        method,
        PathPatternParser.defaultInstance.parse(path),
        requests,
        Duration.ofMinutes(1));
  }

  /**
   * Whether a request calls the operation.
   *
   * @param requestMethod the request's method
   * @param requestPath the request's path, matched decoded
   * @return {@code true} when it spends from this budget
   */
  boolean covers(@NotNull String requestMethod, @NotNull PathContainer requestPath) {
    return method.matches(requestMethod) && path.matches(requestPath);
  }
}
