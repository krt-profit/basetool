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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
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
    ExchangeCatalogRowState state = stateOf(row);
    String code = row.getAbbreviation();
    boolean codePublic =
        row.getP4kValueOrigins().originOf(CODE_COLUMN, code) == P4kValueOrigin.UNENCRYPTED;
    if (row.isHidden() || state.withheldFromPublic() || !codePublic) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogManufacturerPublicDto(
            row.getId(), row.getP4kUuid(), state.retired(), code));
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
