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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jetbrains.annotations.Nullable;

/**
 * The way a job was started: the web or one exchange client. A job answers only to its member
 * through its own channel (REQ-TRADE-039).
 *
 * @param clientId the exchange client's id, or {@code null} for the web
 */
public record RouteJobChannel(@Nullable String clientId) {

  /** The web. */
  public static final RouteJobChannel WEB = new RouteJobChannel(null);

  /**
   * Whether an exchange client is behind the channel.
   *
   * @return {@code false} for the web
   */
  @JsonIgnore
  public boolean isExchange() {
    return clientId != null;
  }
}
