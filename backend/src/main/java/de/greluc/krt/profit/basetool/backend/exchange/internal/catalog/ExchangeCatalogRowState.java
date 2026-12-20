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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The source state of a catalogue row every domain derives the same way: which game sources know it
 * and which of them retired it (REQ-CATX-003).
 *
 * @param p4kKnown whether the P4K knows the row
 * @param p4kHiddenAt when a review hid the row, or {@code null}
 * @param p4kDeletedAt when the P4K import last missed the row, or {@code null}
 * @param scWikiKnown whether the SC Wiki knows the row
 * @param scWikiDeletedAt when the SC Wiki dropped the row, or {@code null}
 * @param uexDeletedAt when UEX dropped the row, or {@code null}
 */
record ExchangeCatalogRowState(
    boolean p4kKnown,
    @Nullable Instant p4kHiddenAt,
    @Nullable Instant p4kDeletedAt,
    boolean scWikiKnown,
    @Nullable Instant scWikiDeletedAt,
    @Nullable Instant uexDeletedAt) {

  /**
   * Returns the retirement the leading source states: the P4K for a row it knows, else the SC Wiki
   * for a row it knows, else UEX.
   *
   * @return the retirement, or {@code null} when the leading source keeps the row
   */
  @Nullable
  ExchangeCatalogRetiredDto retired() {
    if (p4kKnown) {
      if (p4kHiddenAt != null) {
        return retiredAt(ExchangeCatalogRetiredReason.P4K_HIDDEN, p4kHiddenAt);
      }
      return retiredAt(ExchangeCatalogRetiredReason.P4K_DELETED, p4kDeletedAt);
    }
    if (scWikiKnown) {
      return retiredAt(ExchangeCatalogRetiredReason.SC_WIKI_DELETED, scWikiDeletedAt);
    }
    return retiredAt(ExchangeCatalogRetiredReason.UEX_DELETED, uexDeletedAt);
  }

  /**
   * Tells whether the retirement keeps the row out of the public variant: a P4K hiding, or any
   * retirement other than the P4K deletion (REQ-CATX-002).
   *
   * @return {@code true} when the row is not public for its state alone
   */
  boolean withheldFromPublic() {
    ExchangeCatalogRetiredDto retired = retired();
    return p4kHiddenAt != null
        || (retired != null
            && !ExchangeCatalogRetiredReason.P4K_DELETED.name().equals(retired.reason()));
  }

  /**
   * Lists the game sources that know the row.
   *
   * @return {@code P4K} and {@code SC_WIKI} as they apply, {@code UNKNOWN} alone when neither does
   */
  @NotNull
  List<String> sources() {
    List<String> sources = new ArrayList<>();
    if (p4kKnown) {
      sources.add(ExchangeCatalogDataSource.P4K.name());
    }
    if (scWikiKnown) {
      sources.add(ExchangeCatalogDataSource.SC_WIKI.name());
    }
    if (sources.isEmpty()) {
      sources.add(ExchangeCatalogDataSource.UNKNOWN.name());
    }
    return sources;
  }

  /**
   * Builds a retirement when it has a time.
   *
   * @param reason the reason
   * @param at when the source retired the row, or {@code null}
   * @return the retirement, or {@code null} without a time
   */
  @Nullable
  private static ExchangeCatalogRetiredDto retiredAt(
      @NotNull ExchangeCatalogRetiredReason reason, @Nullable Instant at) {
    return at == null ? null : new ExchangeCatalogRetiredDto(reason.name(), at);
  }
}
