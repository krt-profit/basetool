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

package de.greluc.krt.profit.basetool.backend.audit.api;

import org.jetbrains.annotations.NotNull;

/**
 * The audit event types of Materialbörse, the material-exchange trade board ({@link
 * AuditDomain#MARKET}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum MarketAuditEventType implements AuditEventType {
  /** A Materialbörse offer or request was linked to the surviving catalogue item or material. */
  MARKET_CATALOGUE_REASSIGNED,
  /** A Lager row was released to the Materialbörse (an offer became publicly listed). */
  MARKET_OFFER_RELEASED,
  /** An offer was taken off the board (deactivated) by its owner. */
  MARKET_OFFER_DEACTIVATED,
  /** A stock book-out lowered an offer's offered amount or item quantity to what the row holds. */
  MARKET_OFFER_REDUCED,
  /** A stock book-out emptied the row an offer stood on, and the offer went with it. */
  MARKET_OFFER_REMOVED,
  /**
   * A patch change wiped the stock the active offers stood on, and the offers ended — one summary
   * event per trigger with the count; the subject is the patch change (REQ-PATCH-017).
   */
  MARKET_OFFERS_ENDED_BY_PATCH,
  /** An offer's trade remark was edited by its owner. */
  MARKET_REMARK_UPDATED,
  /** A member registered interest in an offer ("Interesse anmelden"). */
  MARKET_INTEREST_REGISTERED,
  /** A member withdrew their interest from an offer ("Interesse zurückziehen"). */
  MARKET_INTEREST_WITHDRAWN,
  /**
   * A wanted-listing (Gesuch) was posted to the Materialbörse (a request became publicly listed).
   */
  MARKET_REQUEST_CREATED,
  /** A request's desired quantity / minimum quality / description was edited by its owner. */
  MARKET_REQUEST_UPDATED,
  /** A request was withdrawn from the board (deactivated) by its owner. */
  MARKET_REQUEST_DEACTIVATED,
  /** A member signalled they can supply a request ("Ich kann liefern"). */
  MARKET_REQUEST_INTEREST_SIGNALLED,
  /** A member withdrew their fulfilment signal from a request. */
  MARKET_REQUEST_INTEREST_WITHDRAWN,
  /** The Materialbörse audit log was exported as a PDF or JSON for a period. */
  MARKET_AUDIT_EXPORTED,
  /** Materialbörse audit rows older than an admin-chosen cutoff were purged (retention). */
  MARKET_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#MARKET}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#MARKET}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.MARKET;
  }
}
