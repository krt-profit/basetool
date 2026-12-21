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

import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A P4K correction whose corrected value the catalogue holds now (REQ-CATX-015): its p4kx address,
 * the raw value the latest applying run saw and what a member client may learn about it. The author
 * is never part of it.
 *
 * @param exportPath the field path through the p4kx record, e.g. {@code stats.shield.maxHealth}
 * @param index the list entry the path reaches, or {@code null} for the value itself
 * @param raw the raw value of the export, a JSON string, number, boolean or {@code null}
 * @param since when the correction was made
 * @param state {@link State#RAW_CHANGED} while the raw value differs from the one the correction
 *     stands against
 * @param source who made the correction
 * @param reasonDe the German reason, {@code null} for an scmdb correction
 * @param reasonEn the English reason, {@code null} for an scmdb correction without a note
 * @param evidence the evidence link, or {@code null}
 * @param confirmedBuild the build of the run that last applied the correction, or {@code null} when
 *     that run is unknown
 */
public record CatalogueCorrection(
    @NotNull String exportPath,
    @Nullable Integer index,
    @NotNull JsonNode raw,
    @NotNull Instant since,
    @NotNull State state,
    @NotNull Source source,
    @Nullable String reasonDe,
    @Nullable String reasonEn,
    @Nullable String evidence,
    @Nullable Build confirmedBuild) {

  /** Whether the raw value still matches the one the correction stands against. */
  public enum State {

    /** The raw value is the one the correction stands against. */
    ACTIVE,

    /** The export carries another raw value; a curator has not kept or lifted the correction. */
    RAW_CHANGED
  }

  /** Who made a correction. */
  public enum Source {

    /** A catalogue curator. */
    CURATOR,

    /** The scmdb sync, from scmdb's data-issues file. */
    SCMDB
  }

  /**
   * A game build an import run read.
   *
   * @param version the build's version text, or {@code null}
   * @param changeNumber the build's change number
   */
  public record Build(@Nullable String version, long changeNumber) {}
}
