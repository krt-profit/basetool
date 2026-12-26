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

package de.greluc.krt.profit.basetool.ingest.relay;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * What a backend refusal tells a client beside its code: only values of a known shape are kept.
 *
 * @param retryAfter the whole seconds to wait, or {@code null}
 * @param pointer the JSON pointer of the refused reference (REQ-TXCH-004), or {@code null}
 * @param starSystems the names of the star systems out of reach (REQ-TXCH-021)
 */
public record RefusalHints(
    @Nullable String retryAfter,
    @Nullable String pointer,
    @NotNull @Unmodifiable List<String> starSystems) {

  /** No hint. */
  public static final RefusalHints NONE = new RefusalHints(null, null, List.of());

  private static final String SECONDS = "[1-9][0-9]{0,5}";
  private static final String POINTER = "(/[A-Za-z0-9]{1,40}){1,8}";
  private static final int MAX_NAME = 200;
  private static final int MAX_NAMES = 50;

  /**
   * Reads the hints of a refusal.
   *
   * @param problem the backend's problem
   * @param retryAfter its {@code Retry-After}, or {@code null}
   * @return the hints of a known shape
   */
  static @NotNull RefusalHints of(@NotNull JsonNode problem, @Nullable String retryAfter) {
    String pointer = text(problem.get("pointer"));
    JsonNode names = problem.get("starSystems");
    return new RefusalHints(
        retryAfter != null && retryAfter.matches(SECONDS) ? retryAfter : null,
        pointer != null && pointer.matches(POINTER) ? pointer : null,
        names == null || !names.isArray()
            ? List.of()
            : names
                .valueStream()
                .filter(JsonNode::isString)
                .map(JsonNode::stringValue)
                .filter(name -> !name.isBlank() && name.length() <= MAX_NAME)
                .limit(MAX_NAMES)
                .toList());
  }

  private static @Nullable String text(@Nullable JsonNode node) {
    return node != null && node.isString() ? node.stringValue() : null;
  }
}
