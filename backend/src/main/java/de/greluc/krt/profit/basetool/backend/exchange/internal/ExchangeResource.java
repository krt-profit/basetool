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

import java.util.Arrays;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A resource clients write through the exchange: journaled, undoable and guarded against mass
 * changes (REQ-XCH-015, REQ-XCH-021, REQ-XCH-022, REQ-XCH-042).
 *
 * <p>Its constant names are the values of the journal and bulk-undo {@code resource} columns.
 */
public enum ExchangeResource {
  /** The member's personal blueprints, keyed by product. */
  BLUEPRINT,

  /** The member's stock, keyed by lot. */
  STOCK,

  /** The member's ships. */
  SHIP,

  /** The shared stock of the member's units, keyed by unit and lot; its writes by entry. */
  ORG_STOCK,

  /** The member's own refinery orders, keyed by order id (REQ-XCH-051). */
  REFINERY_ORDER,

  /** The member's loaners, keyed by loaner id (REQ-XCH-060). */
  LOANER,

  /**
   * The loadouts of the member's ships and loaners, keyed by loadout id; a ship's active mark by a
   * key of its own (REQ-LXCH-006).
   */
  LOADOUT,

  /**
   * The private notes of the member's loadouts, keyed by note id and journaled without their text;
   * no undo covers them, and no admin learns of them (REQ-LXCH-008).
   */
  LOADOUT_NOTE;

  /**
   * The resource's name in a staged mass change ({@code ConnectedAppMassChangeRequestDto}).
   *
   * @return {@code blueprints}, {@code stock}, {@code ships}, {@code org-stock}, {@code
   *     refinery-orders}, {@code loaners}, {@code loadouts} or {@code loadout-notes}
   */
  @NotNull
  public String massChangeName() {
    return switch (this) {
      case BLUEPRINT -> "blueprints";
      case STOCK -> "stock";
      case SHIP -> "ships";
      case ORG_STOCK -> "org-stock";
      case REFINERY_ORDER -> "refinery-orders";
      case LOANER -> "loaners";
      case LOADOUT -> "loadouts";
      case LOADOUT_NOTE -> "loadout-notes";
    };
  }

  /**
   * The write capability a client needs to change this resource.
   *
   * @return the capability
   */
  @NotNull
  public ExchangeCapability writeCapability() {
    return switch (this) {
      case BLUEPRINT -> ExchangeCapability.BLUEPRINTS_WRITE;
      case STOCK -> ExchangeCapability.STOCK_WRITE;
      case SHIP, LOANER -> ExchangeCapability.HANGAR_WRITE;
      case ORG_STOCK -> ExchangeCapability.ORGSTOCK_WRITE;
      case REFINERY_ORDER -> ExchangeCapability.REFINERY_WRITE;
      case LOADOUT -> ExchangeCapability.LOADOUTS_WRITE;
      case LOADOUT_NOTE -> ExchangeCapability.LOADOUTS_NOTES;
    };
  }

  /**
   * The value of the {@code resource} tag on the resource's mass-change metric.
   *
   * @return {@code blueprint}, {@code stock}, {@code ship}, {@code org_stock}, {@code
   *     refinery_order}, {@code loaner}, {@code loadout} or {@code loadout_note}
   */
  @NotNull
  public String metricTag() {
    return switch (this) {
      case BLUEPRINT -> "blueprint";
      case STOCK -> "stock";
      case SHIP -> "ship";
      case ORG_STOCK -> "org_stock";
      case REFINERY_ORDER -> "refinery_order";
      case LOANER -> "loaner";
      case LOADOUT -> "loadout";
      case LOADOUT_NOTE -> "loadout_note";
    };
  }

  /**
   * The change feed that sequences this resource's writes.
   *
   * @return the feed of the same name
   */
  @NotNull
  public ExchangeFeedResource feed() {
    return switch (this) {
      case BLUEPRINT -> ExchangeFeedResource.BLUEPRINT;
      case STOCK -> ExchangeFeedResource.STOCK;
      case SHIP -> ExchangeFeedResource.SHIP;
      case ORG_STOCK -> ExchangeFeedResource.ORG_STOCK;
      case REFINERY_ORDER -> ExchangeFeedResource.REFINERY_ORDER;
      case LOANER -> ExchangeFeedResource.LOANER;
      case LOADOUT -> ExchangeFeedResource.LOADOUT;
      case LOADOUT_NOTE -> ExchangeFeedResource.LOADOUT_NOTE;
    };
  }

  /**
   * Maps a staged mass change's resource name to its resource.
   *
   * @param name the name, as {@link #massChangeName()} spells it
   * @return the resource, or empty for any other value
   */
  @NotNull
  public static Optional<ExchangeResource> fromMassChangeName(@Nullable String name) {
    return name == null
        ? Optional.empty()
        : Arrays.stream(values()).filter(r -> name.equals(r.massChangeName())).findFirst();
  }
}
