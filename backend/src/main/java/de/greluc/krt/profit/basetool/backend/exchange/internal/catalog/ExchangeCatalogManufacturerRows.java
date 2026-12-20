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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueManufacturerReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code manufacturers} (REQ-CATX-011): the member variant carries
 * every row, the public variant only rows no admin hid whose code the unencrypted game data
 * attests.
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogManufacturerRows implements ExchangeCatalogRowSource {

  /** The column the P4K import attests the short code under. */
  static final String CODE_COLUMN = "abbreviation";

  /** Orders the manufacturers by their id's text. */
  private static final Comparator<Manufacturer> BY_ID_TEXT =
      Comparator.comparing(row -> row.getId().toString());

  private final CatalogueManufacturerReader reader;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.MANUFACTURERS;
  }

  @NotNull
  @Override
  public CatalogueRedirectKind redirectKind() {
    return CatalogueRedirectKind.MANUFACTURER;
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<Manufacturer> sorted = new ArrayList<>(reader.allManufacturers());
    sorted.sort(BY_ID_TEXT);
    return switch (variant) {
      case MEMBER -> sorted.stream().map(ExchangeCatalogManufacturerRows::memberRow).toList();
      case PUBLIC ->
          sorted.stream()
              .map(ExchangeCatalogManufacturerRows::publicRow)
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Maps a manufacturer to its member row.
   *
   * @param row the manufacturer
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogManufacturerDto memberRow(@NotNull Manufacturer row) {
    ExchangeCatalogRetiredDto retired = retiredOf(row);
    return new ExchangeCatalogManufacturerDto(
        row.getId(),
        row.getP4kUuid(),
        retired,
        !row.isHidden() && retired == null,
        sourcesOf(row),
        row.getAbbreviation(),
        row.getName(),
        row.getIsItemManufacturer(),
        row.getIsVehicleManufacturer());
  }

  /**
   * Maps a manufacturer to its public row: none for a hidden row, a row retired for another reason
   * than the P4K deletion, or a row whose code the unencrypted game data does not attest.
   *
   * @param row the manufacturer
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogManufacturerPublicDto> publicRow(
      @NotNull Manufacturer row) {
    ExchangeCatalogRetiredDto retired = retiredOf(row);
    boolean retiredOtherwise =
        retired != null
            && !ExchangeCatalogRetiredReason.P4K_DELETED.name().equals(retired.reason());
    String code = row.getAbbreviation();
    boolean codePublic =
        row.getP4kValueOrigins().originOf(CODE_COLUMN, code) == P4kValueOrigin.UNENCRYPTED;
    if (row.isHidden() || row.getP4kHiddenAt() != null || retiredOtherwise || !codePublic) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogManufacturerPublicDto(row.getId(), row.getP4kUuid(), retired, code));
  }

  /**
   * Returns the retirement the leading source states: the P4K for a row it knows, else the SC Wiki
   * for a row it knows, else UEX.
   *
   * @param row the manufacturer
   * @return the retirement, or {@code null} when the leading source keeps the row
   */
  @Nullable
  private static ExchangeCatalogRetiredDto retiredOf(@NotNull Manufacturer row) {
    if (row.getP4kUuid() != null) {
      if (row.getP4kHiddenAt() != null) {
        return retired(ExchangeCatalogRetiredReason.P4K_HIDDEN, row.getP4kHiddenAt());
      }
      return retired(ExchangeCatalogRetiredReason.P4K_DELETED, row.getP4kDeletedAt());
    }
    if (row.getScwikiUuid() != null) {
      return retired(ExchangeCatalogRetiredReason.SC_WIKI_DELETED, row.getScwikiDeletedAt());
    }
    return retired(ExchangeCatalogRetiredReason.UEX_DELETED, row.getUexDeletedAt());
  }

  /**
   * Builds a retirement when it has a time.
   *
   * @param reason the reason
   * @param at when the source retired the row, or {@code null}
   * @return the retirement, or {@code null} without a time
   */
  @Nullable
  private static ExchangeCatalogRetiredDto retired(
      @NotNull ExchangeCatalogRetiredReason reason, @Nullable Instant at) {
    return at == null ? null : new ExchangeCatalogRetiredDto(reason.name(), at);
  }

  /**
   * Lists the game sources that know a manufacturer.
   *
   * @param row the manufacturer
   * @return {@code P4K} and {@code SC_WIKI} as they apply, {@code UNKNOWN} alone when neither does
   */
  @NotNull
  private static List<String> sourcesOf(@NotNull Manufacturer row) {
    List<String> sources = new ArrayList<>();
    if (row.getP4kUuid() != null) {
      sources.add(ExchangeCatalogDataSource.P4K.name());
    }
    if (row.getScwikiUuid() != null) {
      sources.add(ExchangeCatalogDataSource.SC_WIKI.name());
    }
    if (sources.isEmpty()) {
      sources.add(ExchangeCatalogDataSource.UNKNOWN.name());
    }
    return sources;
  }
}
