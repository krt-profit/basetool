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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

/**
 * The order in which the patch-change effects run and lock (REQ-PATCH-065): stock lots and rows
 * before the loaner locks of every member the later effects touch and the ships, as the backend's
 * lock order puts them, then the refinery orders, the money, the reputation, the active loadouts
 * and the home-location phase.
 */
final class PatchEffectOrder {

  /** The stock wipe: material scopes, stock rows, offers, pledges and job-order stock losses. */
  static final int STOCK = 100;

  /** The loaner locks: loaner grants and the members of the ship wipe and the loadout reset. */
  static final int MEMBER_LOCKS = 150;

  /** The ship wipe: ships and their mission units. */
  static final int SHIPS = 200;

  /** The refinery cancellation: the running refinery orders. */
  static final int REFINERY = 300;

  /** The currency wipe: aUEC orders, Bank requests, purchasing deals, accounts and holders. */
  static final int CURRENCY = 400;

  /** The reputation reset: the members' standings. */
  static final int REPUTATION = 500;

  /** The reset of the active loadouts: the marks of the ships the ship wipe left. */
  static final int LOADOUTS = 600;

  /** The home-location prompt: the phase, which locks nothing. */
  static final int HOME_LOCATION = 700;

  private PatchEffectOrder() {}
}
