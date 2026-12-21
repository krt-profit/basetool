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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the P4K corrections the catalogue exchange marks on its rows (REQ-CATX-015). */
public interface CatalogueCorrectionReader {

  /** A catalogue kind whose records the exchange delivers with correction markers. */
  enum Kind {

    /** The P4K manufacturer records. */
    MANUFACTURER,

    /** The P4K item records. */
    ITEM,

    /** The P4K blueprint records. */
    BLUEPRINT,

    /** The P4K blueprint pool records. */
    BLUEPRINT_POOL,

    /** The P4K commodity records. */
    COMMODITY,

    /** The P4K resource group records. */
    RESOURCE_GROUP,

    /** The P4K resource type records. */
    RESOURCE_TYPE,

    /** The P4K contract and sub-contract records. */
    CONTRACT,

    /** The P4K contract scenario records. */
    CONTRACT_SCENARIO,

    /** The P4K faction reputation records. */
    FACTION_REPUTATION,

    /** The P4K reputation scope records. */
    REPUTATION_SCOPE,

    /** The P4K reputation standing records. */
    REPUTATION_STANDING,

    /** The P4K game faction records. */
    GAME_FACTION,

    /** The P4K ship and vehicle records. */
    SHIP,

    /** The P4K starmap object records. */
    STARMAP_OBJECT,

    /** The P4K shop records, keyed by the GUID derived from the shop's key. */
    SHOP
  }

  /**
   * Returns the live corrections of a kind that the latest applying run replaced a value with, one
   * per address (a curator's over an scmdb one), each with a raw value that is a plain JSON value;
   * a correction of a game text, one the export fixed and one whose path reaches nothing are left
   * out.
   *
   * @param kind the kind
   * @return the corrections by the P4K GUID of their record, each list ordered by path and index
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<CatalogueCorrection>> appliedCorrections(@NotNull Kind kind);
}
