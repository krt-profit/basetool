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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogEntryDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Turns the corrections of a row's record into the markers of one variant (REQ-CATX-015): a
 * correction appears only where the variant delivers the corrected field, and not at all while the
 * P4K deletion retired the record, since a correction then rests.
 */
final class ExchangeCatalogCorrections {

  /** Non-instantiable. */
  private ExchangeCatalogCorrections() {}

  /**
   * Places a correction in a row: the JSON Pointer of the field that carries its corrected value.
   */
  @FunctionalInterface
  interface Placement {

    /**
     * Finds the field of the row that carries a correction's value.
     *
     * @param correction the correction
     * @return the field's JSON Pointer, or {@code null} when the variant does not deliver it
     */
    @Nullable
    String pointer(@NotNull CatalogueCorrection correction);
  }

  /**
   * Reads the corrections of a row's record.
   *
   * @param byRecord the corrections by record GUID
   * @param guid the row's P4K GUID, or {@code null}
   * @param p4kDeletedAt when the P4K import last missed the record, or {@code null}
   * @return the record's corrections, empty for a row without a GUID or a deleted record
   */
  @NotNull
  @Unmodifiable
  static List<CatalogueCorrection> of(
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord,
      @Nullable UUID guid,
      @Nullable Instant p4kDeletedAt) {
    if (guid == null || p4kDeletedAt != null) {
      return List.of();
    }
    return byRecord.getOrDefault(guid, List.of());
  }

  /**
   * Builds the member markers: the public marker with the reason, the evidence, the source and the
   * confirming build.
   *
   * @param corrections the record's corrections
   * @param placement where the member row carries each corrected value
   * @return the markers of the delivered fields, in the corrections' order
   */
  @NotNull
  static List<ExchangeCatalogCorrectionDto> member(
      @NotNull List<CatalogueCorrection> corrections, @NotNull Placement placement) {
    return markers(corrections, placement, ExchangeCatalogCorrections::memberMarker);
  }

  /**
   * Builds the public markers, without reason, evidence, source or build.
   *
   * @param corrections the record's corrections
   * @param placement where the public row carries each corrected value
   * @return the markers of the delivered fields, in the corrections' order
   */
  @NotNull
  static List<ExchangeCatalogCorrectionPublicDto> publicOf(
      @NotNull List<CatalogueCorrection> corrections, @NotNull Placement placement) {
    return markers(
        corrections,
        placement,
        (correction, pointer) ->
            new ExchangeCatalogCorrectionPublicDto(
                pointer,
                correction.exportPath(),
                correction.index(),
                correction.raw(),
                correction.since(),
                correction.state().name()));
  }

  /**
   * Maps every correction the row delivers to its marker.
   *
   * @param corrections the record's corrections
   * @param placement where the row carries each corrected value
   * @param marker builds the marker of a placed correction
   * @param <T> the marker's type
   * @return the markers, in the corrections' order
   */
  @NotNull
  private static <T> List<T> markers(
      @NotNull List<CatalogueCorrection> corrections,
      @NotNull Placement placement,
      @NotNull BiFunction<CatalogueCorrection, String, T> marker) {
    List<T> markers = new ArrayList<>();
    for (CatalogueCorrection correction : corrections) {
      String pointer = placement.pointer(correction);
      if (pointer != null) {
        markers.add(marker.apply(correction, pointer));
      }
    }
    return markers;
  }

  /**
   * Builds the member marker of a placed correction.
   *
   * @param correction the correction
   * @param pointer the field that carries its value
   * @return the marker, never with the author
   */
  @NotNull
  private static ExchangeCatalogCorrectionDto memberMarker(
      @NotNull CatalogueCorrection correction, @NotNull String pointer) {
    CatalogueCorrection.Build build = correction.confirmedBuild();
    return new ExchangeCatalogCorrectionDto(
        pointer,
        correction.exportPath(),
        correction.index(),
        correction.raw(),
        correction.since(),
        correction.state().name(),
        new ExchangeCatalogCorrectionDto.Reason(correction.reasonDe(), correction.reasonEn()),
        correction.evidence(),
        correction.source().name(),
        build == null
            ? null
            : new ExchangeCatalogEntryDto.Build(build.version(), build.changeNumber()));
  }
}
