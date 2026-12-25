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

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** What an exchange write did to one entry, as the journal records it (REQ-XCH-022). */
@Getter
@RequiredArgsConstructor
public enum ExchangeJournalAction {
  BLUEPRINT_ADD(ExchangeResource.BLUEPRINT),
  BLUEPRINT_REMOVE(ExchangeResource.BLUEPRINT),
  STOCK_SET_QUANTITY(ExchangeResource.STOCK),
  STOCK_SHARE(ExchangeResource.STOCK),
  STOCK_UNSHARE(ExchangeResource.STOCK),
  SHIP_LINK(ExchangeResource.SHIP),
  SHIP_UPSERT(ExchangeResource.SHIP),
  SHIP_REMOVE(ExchangeResource.SHIP),
  ORG_STOCK_BOOK_IN(ExchangeResource.ORG_STOCK),
  ORG_STOCK_BOOK_OUT(ExchangeResource.ORG_STOCK),
  ORG_STOCK_SELL(ExchangeResource.ORG_STOCK),
  ORG_STOCK_MOVE_LOCATION(ExchangeResource.ORG_STOCK),
  ORG_STOCK_MOVE_HOLDER(ExchangeResource.ORG_STOCK),
  ORG_STOCK_MOVE_POOL(ExchangeResource.ORG_STOCK),
  ORG_STOCK_NOTE(ExchangeResource.ORG_STOCK),
  ORG_STOCK_STOLEN(ExchangeResource.ORG_STOCK),
  ORG_STOCK_EARMARK_ADD(ExchangeResource.ORG_STOCK),
  ORG_STOCK_EARMARK_CHANGE(ExchangeResource.ORG_STOCK),
  ORG_STOCK_EARMARK_REMOVE(ExchangeResource.ORG_STOCK),
  REFINERY_CREATE(ExchangeResource.REFINERY_ORDER),
  REFINERY_UPDATE(ExchangeResource.REFINERY_ORDER),
  REFINERY_GOOD_ADD(ExchangeResource.REFINERY_ORDER),
  REFINERY_GOOD_UPDATE(ExchangeResource.REFINERY_ORDER),
  REFINERY_GOOD_REMOVE(ExchangeResource.REFINERY_ORDER),
  REFINERY_CANCEL(ExchangeResource.REFINERY_ORDER),
  REFINERY_DELETE(ExchangeResource.REFINERY_ORDER),
  REFINERY_PICKUP(ExchangeResource.REFINERY_ORDER),
  LOANER_UPDATE(ExchangeResource.LOANER),
  LOANER_HIDE(ExchangeResource.LOANER),
  LOANER_SHOW(ExchangeResource.LOANER),
  LOADOUT_LINK(ExchangeResource.LOADOUT),
  LOADOUT_CREATE(ExchangeResource.LOADOUT),
  LOADOUT_UPDATE(ExchangeResource.LOADOUT),
  LOADOUT_SLOTS(ExchangeResource.LOADOUT),
  LOADOUT_ACTIVATE(ExchangeResource.LOADOUT),
  LOADOUT_DELETE(ExchangeResource.LOADOUT),

  LOADOUT_NOTE_SET(ExchangeResource.LOADOUT_NOTE),
  LOADOUT_NOTE_DELETE(ExchangeResource.LOADOUT_NOTE);

  /** The resource the action belongs to. */
  @NotNull private final ExchangeResource resource;
}
