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

package de.greluc.krt.profit.basetool.testsupport.exchange;

import java.util.List;
import org.jetbrains.annotations.Unmodifiable;

/** The part of the loadouts and their share codes in {@link ExchangeSeam}. */
final class ExchangeLoadoutSeam {

  /** The relay operations on loadouts and share codes. */
  static final @Unmodifiable List<RelayOperation> OPERATIONS =
      List.of(
          new RelayOperation(
              "GET",
              "/me/loadouts",
              "/me/loadouts",
              "exchange.loadouts.read",
              true,
              null,
              "page.schema.json#/$defs/loadoutPage"),
          new RelayOperation(
              "GET",
              "/me/loadouts/{id}/resolved",
              "/me/loadouts/{id}/resolved",
              "exchange.loadouts.read",
              false,
              null,
              "resolved-loadout.schema.json"),
          new RelayOperation(
              "POST",
              "/me/loadouts/changes",
              "/me/loadouts/changes",
              "exchange.loadouts.write",
              false,
              "change-set.schema.json#/$defs/loadoutChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "GET",
              "/me/loadouts/{id}/notes",
              "/me/loadouts/{id}/notes",
              "exchange.loadouts.notes",
              false,
              null,
              "loadout-notes.schema.json"),
          new RelayOperation(
              "POST",
              "/me/loadouts/{id}/notes/changes",
              "/me/loadouts/{id}/notes/changes",
              "exchange.loadouts.notes",
              false,
              "change-set.schema.json#/$defs/loadoutNoteChangeSet",
              "change-result.schema.json"),
          new RelayOperation(
              "POST",
              "/me/loadouts/{id}/share",
              "/me/loadouts/{id}/share",
              "exchange.loadouts.share",
              false,
              null,
              "loadout-share.schema.json#/$defs/share"),
          new RelayOperation(
              "POST",
              "/me/loadouts/{id}/share/end",
              "/me/loadouts/{id}/share/end",
              "exchange.loadouts.share",
              false,
              null,
              "loadout-share.schema.json#/$defs/share"),
          new RelayOperation(
              "POST",
              "/me/loadouts/take-over",
              "/me/loadouts/take-over",
              "exchange.loadouts.write",
              false,
              "loadout-share.schema.json#/$defs/takeOver",
              "loadout-share.schema.json#/$defs/takenOver"),
          new RelayOperation(
              "POST",
              "/share-codes/open",
              "/share-codes/open",
              ExchangeSeam.SHARE_CODE_CAPABILITY,
              false,
              "loadout-share.schema.json#/$defs/code",
              "loadout-share.schema.json#/$defs/opened"));

  /** Not instantiable. */
  private ExchangeLoadoutSeam() {}
}
