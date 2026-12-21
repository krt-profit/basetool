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

package de.greluc.krt.profit.basetool.ingest.observability;

import jakarta.servlet.ServletRequest;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * How a public catalogue request ended, the {@code outcome} label of its metric and access-log line
 * (REQ-CATX-017, REQ-OBS-027). The part of the gateway that refuses a request names its outcome on
 * the request with {@link #mark}; every other answer is read from its status.
 */
public enum PublicCatalogOutcome {

  /** {@code 200}. */
  OK,

  /** {@code 304}: the caller holds the current version. */
  NOT_MODIFIED,

  /** {@code 404}: no public route has this path or method. */
  NOT_FOUND,

  /** {@code 410}: the version expired. */
  GONE,

  /** {@code 429 RATE_LIMITED}: the network's per-minute limit. */
  RATE_LIMITED,

  /** {@code 429 QUOTA_EXCEEDED}: the network's daily transfer cap. */
  QUOTA_EXCEEDED,

  /** {@code 503 PUBLIC_CATALOG_BUSY}: the route's global budget. */
  BUSY,

  /** {@code 404} while the route is switched off, or the exchange's own switch is off. */
  DISABLED,

  /** {@code 503 SERVICE_UNAVAILABLE}: the daily counter cannot be reached. */
  UNAVAILABLE,

  /** Any other relay failure. */
  FAILED,

  /** The backend's answer broke its public schema. */
  CONTRACT_BROKEN;

  /** The request attribute an explicit outcome is noted under. */
  static final String ATTRIBUTE = PublicCatalogOutcome.class.getName();

  /**
   * Returns the metric label.
   *
   * @return the name in lower case
   */
  public @NotNull String label() {
    return name().toLowerCase(Locale.ROOT);
  }

  /**
   * Notes this outcome on a request, overriding the one its status would give.
   *
   * @param request the request
   */
  public void mark(@NotNull ServletRequest request) {
    request.setAttribute(ATTRIBUTE, this);
  }

  /**
   * Returns a finished request's outcome: the one noted with {@link #mark}, else the one of its
   * status.
   *
   * @param request the request
   * @param status the answer's status
   * @return the outcome
   */
  public static @NotNull PublicCatalogOutcome of(@NotNull ServletRequest request, int status) {
    if (request.getAttribute(ATTRIBUTE) instanceof PublicCatalogOutcome marked) {
      return marked;
    }
    HttpStatus known = HttpStatus.resolve(status);
    if (known == null) {
      return FAILED;
    }
    return switch (known) {
      case OK -> OK;
      case NOT_MODIFIED -> NOT_MODIFIED;
      case NOT_FOUND -> NOT_FOUND;
      case GONE -> GONE;
      default -> FAILED;
    };
  }
}
