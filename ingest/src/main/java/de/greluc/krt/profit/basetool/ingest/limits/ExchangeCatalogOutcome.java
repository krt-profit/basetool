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

package de.greluc.krt.profit.basetool.ingest.limits;

import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;

/** How an admitted catalogue read ended, the bounded {@code outcome} label (REQ-CATX-014). */
@Getter
@RequiredArgsConstructor
public enum ExchangeCatalogOutcome {

  /** Answered {@code 200}. */
  OK("ok"),

  /** Answered {@code 304}: the client holds the current version. */
  NOT_MODIFIED("not_modified"),

  /** Refused {@code 429 RATE_LIMITED} by a catalogue minute bucket. */
  RATE_LIMITED("rate_limited"),

  /** Refused {@code 429 QUOTA_EXCEEDED} by the daily transfer cap. */
  QUOTA_EXCEEDED("quota_exceeded"),

  /** Answered {@code 410}: the snapshot version is past its retention. */
  EXPIRED("expired"),

  /** Answered {@code 404}: no such version or page. */
  NOT_FOUND("not_found"),

  /** Answered {@code 503 CATALOG_NOT_READY}: the domain has no snapshot yet. */
  NOT_READY("not_ready"),

  /** Any other answer, such as a relay failure or an uncountable transfer. */
  FAILED("failed");

  /** The metric label. */
  private final @NotNull String label;

  /**
   * Classifies an answer by its status and the problem code noted on the request.
   *
   * @param status the answer's status
   * @param code the noted problem code, or {@code null}
   * @return the outcome
   */
  public static @NotNull ExchangeCatalogOutcome of(int status, @Nullable String code) {
    if (ExchangeRefusals.RATE_LIMITED.equals(code)) {
      return RATE_LIMITED;
    }
    if (ExchangeRefusals.QUOTA_EXCEEDED.equals(code)) {
      return QUOTA_EXCEEDED;
    }
    if (ExchangeRelay.CATALOG_NOT_READY.equals(code)) {
      return NOT_READY;
    }
    HttpStatus known = HttpStatus.resolve(status);
    if (known == null) {
      return FAILED;
    }
    return switch (known) {
      case HttpStatus.OK -> ExchangeCatalogOutcome.OK;
      case HttpStatus.NOT_MODIFIED -> ExchangeCatalogOutcome.NOT_MODIFIED;
      case HttpStatus.GONE -> ExchangeCatalogOutcome.EXPIRED;
      case HttpStatus.NOT_FOUND -> ExchangeCatalogOutcome.NOT_FOUND;
      default -> ExchangeCatalogOutcome.FAILED;
    };
  }
}
