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

package de.greluc.krt.profit.basetool.ingest.web;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeLimitProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Counts a {@code resolve} of items against the member's daily catalogue transfer cap of the items
 * domain (REQ-CATX-014): every started block of {@link
 * ExchangeLimitProperties#catalogResolveRefsPerTransfer()} references is one transfer. A resolve of
 * any other kind is not counted. The limit filter gives the transfers back when the answer is not a
 * {@code 200}.
 */
@Component
@RequiredArgsConstructor
class ExchangeResolveTransfers {

  /** The resolve kind that counts against the items domain. */
  static final String KIND_ITEM = "ITEM";

  /** Seconds a client waits when the transfers cannot be counted. */
  private static final long UNAVAILABLE_RETRY_AFTER_SECONDS = 30;

  private final ExchangeCatalogTransfers transfers;
  private final ExchangeLimitProperties limits;
  private final ExchangeRefusals refusals;
  private final ExchangeRelayResponses responses;

  /**
   * Counts a resolve, or refuses it when the cap is exhausted or cannot be counted.
   *
   * @param body the resolve request as sent
   * @param request the admitted request, on which the counted transfers are noted
   * @return {@code 429 QUOTA_EXCEEDED} or {@code 503 SERVICE_UNAVAILABLE}, or {@code null} when the
   *     resolve may run
   */
  @Nullable
  ResponseEntity<?> admit(@NotNull JsonNode body, @NotNull HttpServletRequest request) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    JsonNode kind = body.get("kind");
    JsonNode refs = body.get("refs");
    if (context == null
        || kind == null
        || !kind.isString()
        || !KIND_ITEM.equals(kind.stringValue())
        || refs == null
        || !refs.isArray()
        || refs.isEmpty()) {
      return null;
    }
    Integer override = context.client().catalogTransfersPerDay();
    int limit = override == null ? limits.catalogTransfersPerDay() : override;
    ExchangeCatalogTransfers.Scope scope =
        new ExchangeCatalogTransfers.Scope(
            context.clientId(),
            context.member(),
            ExchangeRoutes.CATALOG_DOMAIN_ITEMS,
            ExchangeRoutes.CATALOG_MEMBER_VARIANT);
    long count = Math.ceilDiv(refs.size(), limits.catalogResolveRefsPerTransfer());
    ExchangeCatalogTransfers.Admission admission;
    try {
      admission = transfers.admitResolve(request, scope, count, limit);
    } catch (ExchangeUnavailableException _) {
      refusals.count(ExchangeRefusals.SERVICE_UNAVAILABLE, context.clientId());
      return responses.unavailable(
          ExchangeRefusals.SERVICE_UNAVAILABLE,
          "The catalogue transfers cannot be counted; try again later.",
          UNAVAILABLE_RETRY_AFTER_SECONDS);
    }
    if (admission != ExchangeCatalogTransfers.Admission.EXHAUSTED) {
      return null;
    }
    refusals.count(ExchangeRefusals.QUOTA_EXCEEDED, context.clientId());
    return responses.quotaExceeded("The daily catalogue transfer cap is exhausted.");
  }
}
