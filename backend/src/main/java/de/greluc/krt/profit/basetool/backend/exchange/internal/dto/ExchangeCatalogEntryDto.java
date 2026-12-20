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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The entry point of a catalogue domain's current snapshot version, in the shape of {@code
 * catalog-entry.schema.json} (REQ-CATX-004).
 *
 * @param domain the domain's slug
 * @param variant {@code MEMBER} or {@code PUBLIC}
 * @param version the snapshot version, also the entry point's ETag
 * @param generatedAt when the version was built
 * @param rowCount the number of rows over all pages
 * @param pageCount the number of pages, at least 1
 * @param pages the relative URL of each page, in page order
 * @param build the game build of the latest applied import, or {@code null} before the first
 * @param patch the patch version, or {@code null} when it is unknown
 * @param importRun the latest applied import, or {@code null} before the first
 * @param completeness whether the import read each P4K kind completely
 * @param lastCorrectionChangeAt when a P4K correction last changed, or {@code null}
 * @param attribution the credit of every source the rows carry values of
 * @param redirects the merged ids of the domain with their final survivor
 */
public record ExchangeCatalogEntryDto(
    @NotNull String domain,
    @NotNull String variant,
    long version,
    @NotNull Instant generatedAt,
    int rowCount,
    int pageCount,
    @NotNull @Unmodifiable List<String> pages,
    @Nullable Build build,
    @Nullable Patch patch,
    @Nullable ImportRun importRun,
    @NotNull @Unmodifiable List<Completeness> completeness,
    @Nullable Instant lastCorrectionChangeAt,
    @NotNull @Unmodifiable List<ExchangeCatalogAttributionDto> attribution,
    @NotNull @Unmodifiable List<Redirect> redirects) {

  /** Copies the lists. */
  public ExchangeCatalogEntryDto {
    pages = List.copyOf(pages);
    completeness = List.copyOf(completeness);
    attribution = List.copyOf(attribution);
    redirects = List.copyOf(redirects);
  }

  /**
   * The game build the latest applied import read.
   *
   * @param version the build's version text, or {@code null}
   * @param changeNumber the build's change number
   */
  public record Build(@Nullable String version, long changeNumber) {}

  /**
   * The patch version of the latest applied import.
   *
   * @param version the patch version, e.g. {@code 4.4.0}
   * @param origin {@code PUBLIC_PATCH} or {@code BRANCH_LOWER_BOUND}
   */
  public record Patch(@NotNull String version, @NotNull String origin) {}

  /**
   * The latest applied import run.
   *
   * @param id the run's id
   * @param exportedAt when p4kx exported the catalogue, or {@code null}
   * @param appliedAt when the import was applied, or {@code null}
   */
  public record ImportRun(
      @NotNull UUID id, @Nullable Instant exportedAt, @Nullable Instant appliedAt) {}

  /**
   * Whether the latest applied import read one P4K kind completely.
   *
   * @param kind the P4K kind's name
   * @param completeness {@code COMPLETE} or {@code PARTIAL}
   */
  public record Completeness(@NotNull String kind, @NotNull String completeness) {}

  /**
   * A merged id and the row that finally survived it.
   *
   * @param fromBt the retired Basetool id
   * @param toBt the surviving Basetool id
   */
  public record Redirect(@NotNull UUID fromBt, @NotNull UUID toBt) {}
}
