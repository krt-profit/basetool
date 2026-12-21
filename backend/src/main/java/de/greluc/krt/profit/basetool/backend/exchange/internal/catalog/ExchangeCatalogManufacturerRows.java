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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueManufacturerReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code manufacturers} (REQ-CATX-011): the member variant carries
 * every row, the public variant only rows no admin hid whose code the unencrypted game data
 * attests; both mark a corrected code (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogManufacturerRows implements ExchangeCatalogRowSource {

  /** The column the P4K import attests the short code under. */
  static final String CODE_COLUMN = "abbreviation";

  /** The p4kx path of a manufacturer's code. */
  private static final String CODE_PATH = "code";

  /** The JSON Pointer of the code within a row. */
  private static final String CODE_POINTER = "/code";

  /** Orders the manufacturers by their id's text. */
  private static final Comparator<Manufacturer> BY_ID_TEXT =
      Comparator.comparing(row -> row.getId().toString());

  private final CatalogueManufacturerReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.MANUFACTURERS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.MANUFACTURER);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<Manufacturer> sorted = new ArrayList<>(reader.allManufacturers());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.MANUFACTURER);
    return switch (variant) {
      case MEMBER ->
          sorted.stream().map(row -> memberRow(row, correctionsOf(byRecord, row))).toList();
      case PUBLIC ->
          sorted.stream()
              .map(row -> publicRow(row, correctionsOf(byRecord, row)))
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Reads the corrections a manufacturer's row may mark.
   *
   * @param byRecord the corrections by record GUID
   * @param row the manufacturer
   * @return the corrections of its P4K record, empty while the P4K deletion retired it
   */
  @NotNull
  private static List<CatalogueCorrection> correctionsOf(
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord, @NotNull Manufacturer row) {
    return ExchangeCatalogCorrections.of(byRecord, row.getP4kUuid(), row.getP4kDeletedAt());
  }

  /**
   * Places a correction of a manufacturer record: the code is its only delivered P4K value, and a
   * row of either variant carries it.
   *
   * @param correction the correction
   * @return {@code /code} for a correction of the code, else {@code null}
   */
  @Nullable
  private static String placement(@NotNull CatalogueCorrection correction) {
    return CODE_PATH.equals(correction.exportPath()) && correction.index() == null
        ? CODE_POINTER
        : null;
  }

  /**
   * Maps a manufacturer to its member row.
   *
   * @param row the manufacturer
   * @param rowCorrections the corrections of its P4K record
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogManufacturerDto memberRow(
      @NotNull Manufacturer row, @NotNull List<CatalogueCorrection> rowCorrections) {
    ExchangeCatalogRowState state = stateOf(row);
    ExchangeCatalogRetiredDto retired = state.retired();
    return new ExchangeCatalogManufacturerDto(
        row.getId(),
        row.getP4kUuid(),
        retired,
        !row.isHidden() && retired == null,
        state.sources(),
        row.getAbbreviation(),
        row.getName(),
        row.getIsItemManufacturer(),
        row.getIsVehicleManufacturer(),
        ExchangeCatalogCorrections.member(
            rowCorrections, ExchangeCatalogManufacturerRows::placement));
  }

  /**
   * Maps a manufacturer to its public row: none for a hidden row, a row retired for another reason
   * than the P4K deletion, or a row whose code the unencrypted game data does not attest.
   *
   * @param row the manufacturer
   * @param rowCorrections the corrections of its P4K record
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogManufacturerPublicDto> publicRow(
      @NotNull Manufacturer row, @NotNull List<CatalogueCorrection> rowCorrections) {
    ExchangeCatalogRowState state = stateOf(row);
    String code = row.getAbbreviation();
    boolean codePublic =
        row.getP4kValueOrigins().originOf(CODE_COLUMN, code) == P4kValueOrigin.UNENCRYPTED;
    if (row.isHidden() || state.withheldFromPublic() || !codePublic) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogManufacturerPublicDto(
            row.getId(),
            row.getP4kUuid(),
            state.retired(),
            code,
            ExchangeCatalogCorrections.publicOf(
                rowCorrections, ExchangeCatalogManufacturerRows::placement)));
  }

  /**
   * Derives a manufacturer's source state.
   *
   * @param row the manufacturer
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull Manufacturer row) {
    return new ExchangeCatalogRowState(
        row.getP4kUuid() != null,
        row.getP4kHiddenAt(),
        row.getP4kDeletedAt(),
        row.getScwikiUuid() != null,
        row.getScwikiDeletedAt(),
        row.getUexDeletedAt());
  }
}
