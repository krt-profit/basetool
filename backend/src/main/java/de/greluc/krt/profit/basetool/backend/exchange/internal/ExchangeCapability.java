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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A capability a registry client may be granted, identified on the wire and in the database by its
 * OAuth scope (REQ-XCH-004).
 */
@AllArgsConstructor
public enum ExchangeCapability {

  /** The base capability: service document, installation label and account check. */
  CONNECT("exchange.connect"),

  /** Reading the member's own blueprint set. */
  BLUEPRINTS_READ("exchange.blueprints.read"),

  /** Changing the member's own blueprint set. */
  BLUEPRINTS_WRITE("exchange.blueprints.write"),

  /** Reading the member's own stock. */
  STOCK_READ("exchange.stock.read"),

  /** Changing the member's own stock. */
  STOCK_WRITE("exchange.stock.write"),

  /** Reading the member's own hangar: the ships and the loaners. */
  HANGAR_READ("exchange.hangar.read"),

  /** Changing the member's own hangar: the ships and the loaners. */
  HANGAR_WRITE("exchange.hangar.write"),

  /** Reading the member's own loadouts, without their notes and share codes (REQ-LXCH-002). */
  LOADOUTS_READ("exchange.loadouts.read", HANGAR_READ),

  /** Creating, changing and deleting the member's own loadouts (REQ-LXCH-002). */
  LOADOUTS_WRITE("exchange.loadouts.write", LOADOUTS_READ),

  /** Reading and changing the member's private notes on loadouts (REQ-LXCH-002). */
  LOADOUTS_NOTES("exchange.loadouts.notes", LOADOUTS_READ),

  /** Sharing the member's loadouts by share code and ending the shares (REQ-LXCH-002). */
  LOADOUTS_SHARE("exchange.loadouts.share", LOADOUTS_READ),

  /** Reading the anonymised demand of the member's org units. */
  DEMAND_READ("exchange.demand.read"),

  /** Adding the orders of the member's Logistician units to the org demand. */
  DEMAND_DETAILS("exchange.demand.details"),

  /** Reading the member's direct org-unit memberships. */
  ORGUNITS_READ("exchange.orgunits.read"),

  /** Reading the shared stock of the member's direct org units. */
  ORGSTOCK_READ("exchange.orgstock.read"),

  /** Adding the named single entries to the org-stock lots of the member's Logistician units. */
  ORGSTOCK_DETAILS("exchange.orgstock.details"),

  /** Booking stock into and out of the pools of the member's Logistician units. */
  ORGSTOCK_WRITE("exchange.orgstock.write"),

  /** Reading the member's own refinery orders (REQ-XCH-051). */
  REFINERY_READ("exchange.refinery.read"),

  /** Changing the member's own refinery orders (REQ-XCH-052). */
  REFINERY_WRITE("exchange.refinery.write"),

  /** Booking a picked-up order's yield into stock and reading the store choices (REQ-XCH-053). */
  REFINERY_STORE("exchange.refinery.store"),

  /** Submitting blueprint drafts for review in the browser. */
  DRAFTS_BLUEPRINTS("exchange.drafts.blueprints"),

  /** Submitting refinery drafts for review in the browser. */
  DRAFTS_REFINERY("exchange.drafts.refinery"),

  /** Reading the bank accounts the member may view, their history and the own requests. */
  BANK_READ("exchange.bank.read"),

  /** Raising, correcting and cancelling the member's own booking requests. */
  BANK_REQUEST("exchange.bank.request"),

  /** Reading, as bank staff, the open requests the member may confirm or approve. */
  BANK_QUEUE("exchange.bank.queue"),

  /**
   * Reading the job orders of the member's direct units and those the member works on
   * (REQ-OXCH-001).
   */
  JOB_ORDERS_READ("exchange.joborders.read"),

  /**
   * Creating, as a Logistician of the requesting unit, aUEC orders, and cancelling them and
   * changing their target and comment (REQ-OXCH-001, REQ-OXCH-004).
   */
  JOB_ORDERS_WRITE("exchange.joborders.write"),

  /** Reading the latest patch change and the member's home-location prompt (REQ-PATCH-050). */
  PATCH_READ("exchange.patch.read"),

  /** Making the member's home-location choice (REQ-PATCH-052). */
  PATCH_WRITE("exchange.patch.write", PATCH_READ),

  /** Reading the catalogue domain {@code manufacturers} (REQ-CATX-001, REQ-CATX-011). */
  CATALOG_MANUFACTURERS_READ("exchange.catalog.manufacturers.read"),

  /** Reading the catalogue domain {@code items} (REQ-CATX-001, REQ-CATX-013). */
  CATALOG_ITEMS_READ("exchange.catalog.items.read"),

  /** Reading the catalogue domain {@code blueprints} (REQ-CATX-001, REQ-CATX-018). */
  CATALOG_BLUEPRINTS_READ("exchange.catalog.blueprints.read"),

  /** Reading the catalogue domain {@code commodities} (REQ-CATX-001, REQ-CATX-019). */
  CATALOG_COMMODITIES_READ("exchange.catalog.commodities.read"),

  /** Reading the catalogue domain {@code contracts} (REQ-CATX-001, REQ-CATX-021). */
  CATALOG_CONTRACTS_READ("exchange.catalog.contracts.read"),

  /** Reading the catalogue domain {@code factions} (REQ-CATX-001, REQ-CATX-023). */
  CATALOG_FACTIONS_READ("exchange.catalog.factions.read"),

  /** Reading the catalogue domain {@code ships} (REQ-CATX-001, REQ-CATX-024). */
  CATALOG_SHIPS_READ("exchange.catalog.ships.read"),

  /** Reading the catalogue domain {@code loadouts} (REQ-CATX-001, REQ-CATX-025). */
  CATALOG_LOADOUTS_READ("exchange.catalog.loadouts.read"),

  /** Reading the catalogue domain {@code starmap} (REQ-CATX-001, REQ-CATX-026). */
  CATALOG_STARMAP_READ("exchange.catalog.starmap.read"),

  /** Reading the catalogue domain {@code shops}, member variant only (REQ-CATX-027). */
  CATALOG_SHOPS_READ("exchange.catalog.shops.read"),

  /**
   * Computing and editing trade routes, with the member's stored stop overheads and convoy
   * surcharges (REQ-TXCH-002).
   */
  TRADE_ROUTES_PLAN("exchange.traderoutes.plan"),

  /** Reading the member's saved trade routes (REQ-TXCH-002). */
  TRADE_ROUTES_READ("exchange.traderoutes.read"),

  /** Saving, changing and deleting the member's trade routes (REQ-TXCH-002). */
  TRADE_ROUTES_WRITE("exchange.traderoutes.write", TRADE_ROUTES_READ),

  /** Reading and writing the member's personal flight and flight history (REQ-TXCH-002). */
  TRADE_ROUTES_FLY("exchange.traderoutes.fly"),

  /** Reading the stop-rating aggregates and the member's own reports (REQ-TXCH-002). */
  STOP_RATINGS_READ("exchange.stopratings.read"),

  /** Reporting a stop rating and deleting the member's own report (REQ-TXCH-002). */
  STOP_RATINGS_WRITE("exchange.stopratings.write", STOP_RATINGS_READ);

  /** The OAuth scope that carries this capability. */
  @Getter(onMethod_ = @__(@JsonValue))
  @NotNull
  private final String scope;

  /** The capability this one is granted only together with, or {@code null} for none. */
  @Getter @Nullable private final ExchangeCapability partner;

  /**
   * Creates a capability that is granted on its own.
   *
   * @param scope the OAuth scope that carries it
   */
  ExchangeCapability(@NotNull String scope) {
    this(scope, null);
  }

  /**
   * Resolves a capability from its OAuth scope.
   *
   * @param scope the scope string, compared exactly
   * @return the capability, or empty when no capability carries that scope
   */
  @NotNull
  public static Optional<ExchangeCapability> fromScope(@Nullable String scope) {
    return Arrays.stream(values()).filter(c -> c.scope.equals(scope)).findFirst();
  }

  /**
   * Resolves a capability from its OAuth scope for JSON binding.
   *
   * @param scope the scope string
   * @return the capability
   * @throws IllegalArgumentException when no capability carries that scope
   */
  @NotNull
  @JsonCreator
  public static ExchangeCapability ofScope(@Nullable String scope) {
    return fromScope(scope)
        .orElseThrow(() -> new IllegalArgumentException("Unknown exchange capability: " + scope));
  }
}
