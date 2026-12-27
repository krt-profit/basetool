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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPublicDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code ships} (REQ-CATX-024): the member variant carries every
 * ship type with every value, its display name, its English role and career read through {@link
 * CatalogueDisplayNameReader} (ADR-0468) and every paint, the public variant each value and paint
 * only when the unencrypted game data attests it, no display name, role or career, and only types
 * an admin did not hide with at least one such value; each variant marks the corrected values it
 * delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogShipRows implements ExchangeCatalogRowSource {

  /** Orders the ship types by their id's text. */
  static final Comparator<CatalogueShipFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueShipReader reader;
  private final CatalogueCorrectionReader corrections;
  private final CatalogueDisplayNameReader names;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.SHIPS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.SHIP_TYPE);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueShipFacts> sorted = new ArrayList<>(reader.allShips());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.SHIP);
    return switch (variant) {
      case MEMBER -> {
        Map<UUID, CatalogueDisplayNameReader.ShipTexts> texts = names.shipTexts();
        yield sorted.stream().map(ship -> memberRow(ship, texts.get(ship.id()), byRecord)).toList();
      }
      case PUBLIC ->
          sorted.stream().map(ship -> publicRow(ship, byRecord)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a ship type to its member row, every value and every paint whatever its origin.
   *
   * @param ship the ship type
   * @param texts the type's English role and career, or {@code null} when it has neither
   * @param byRecord the corrections of the ship records by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogShipDto memberRow(
      @NotNull CatalogueShipFacts ship,
      @Nullable CatalogueDisplayNameReader.ShipTexts texts,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(ship);
    ExchangeCatalogRetiredDto retired = state.retired();
    return new ExchangeCatalogShipDto(
        ship.id(),
        ship.p4kUuid(),
        retired,
        ship.shown() && retired == null,
        state.sources(),
        ship.className().value(),
        ship.name(),
        texts == null ? null : texts.role(),
        texts == null ? null : texts.career(),
        ship.manufacturerId().value(),
        ship.manufacturerP4kUuid(),
        ExchangeCatalogVehicleKind.wireNameOf(ship.vehicleKind().value()),
        ship.variantOfId(),
        ship.variantOfP4kUuid().value(),
        ship.size().value(),
        ship.crewSize().value(),
        ship.mass().value(),
        ship.hullHealth().value(),
        ship.cargoScu().value(),
        ship.installedScu().value(),
        ship.craftingScu().value(),
        ship.miningScu().value(),
        ship.cargoContainerScu().value(),
        ship.itemPortTags().value(),
        ship.requiredItemTags().value(),
        ship.paints().stream().map(ExchangeCatalogShipRows::paint).toList(),
        ExchangeCatalogCorrections.member(
            records(ship, byRecord), new ExchangeCatalogShipCorrectionPlacement(ship, false)));
  }

  /**
   * Maps a ship type to its public row: none for a type an admin or a review hid or a source other
   * than the P4K deletion retired, or for a type without a single unencrypted value or paint. The
   * correction markers never make a row public.
   *
   * @param ship the ship type
   * @param byRecord the corrections of the ship records by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogShipPublicDto> publicRow(
      @NotNull CatalogueShipFacts ship, @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(ship);
    if (!ship.shown() || state.withheldFromPublic()) {
      return Optional.empty();
    }
    List<ExchangeCatalogShipPaintDto> paints =
        ship.paints().stream()
            .filter(paint -> paint.origin() == P4kValueOrigin.UNENCRYPTED)
            .map(ExchangeCatalogShipRows::paint)
            .toList();
    if (paints.isEmpty() && columns(ship).noneMatch(CatalogueAttested::unencrypted)) {
      return Optional.empty();
    }
    boolean manufacturerPublic = ship.manufacturerId().unencrypted();
    boolean variantPublic = ship.variantOfP4kUuid().unencrypted();
    return Optional.of(
        new ExchangeCatalogShipPublicDto(
            ship.id(),
            ship.p4kUuid(),
            state.retired(),
            ship.className().unencryptedValue(),
            ship.manufacturerId().unencryptedValue(),
            manufacturerPublic ? ship.manufacturerP4kUuid() : null,
            ExchangeCatalogVehicleKind.wireNameOf(ship.vehicleKind().unencryptedValue()),
            variantPublic ? ship.variantOfId() : null,
            ship.variantOfP4kUuid().unencryptedValue(),
            ship.size().unencryptedValue(),
            ship.crewSize().unencryptedValue(),
            ship.mass().unencryptedValue(),
            ship.hullHealth().unencryptedValue(),
            ship.cargoScu().unencryptedValue(),
            ship.installedScu().unencryptedValue(),
            ship.craftingScu().unencryptedValue(),
            ship.miningScu().unencryptedValue(),
            ship.cargoContainerScu().unencryptedValue(),
            ship.itemPortTags().unencryptedValue(),
            ship.requiredItemTags().unencryptedValue(),
            paints,
            ExchangeCatalogCorrections.publicOf(
                records(ship, byRecord), new ExchangeCatalogShipCorrectionPlacement(ship, true))));
  }

  /**
   * Lists the attested columns a public row can carry.
   *
   * @param ship the ship type
   * @return the columns with their origins
   */
  @NotNull
  private static Stream<CatalogueAttested<?>> columns(@NotNull CatalogueShipFacts ship) {
    return Stream.of(
        ship.className(),
        ship.manufacturerId(),
        ship.vehicleKind(),
        ship.variantOfP4kUuid(),
        ship.size(),
        ship.crewSize(),
        ship.mass(),
        ship.hullHealth(),
        ship.cargoScu(),
        ship.installedScu(),
        ship.craftingScu(),
        ship.miningScu(),
        ship.cargoContainerScu(),
        ship.itemPortTags(),
        ship.requiredItemTags());
  }

  /**
   * Reads the corrections of a ship type's record.
   *
   * @param ship the ship type
   * @param byRecord the corrections of the ship records by GUID
   * @return the record's corrections the variants may mark
   */
  @NotNull
  private static List<CatalogueCorrection> records(
      @NotNull CatalogueShipFacts ship, @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    return ExchangeCatalogCorrections.of(byRecord, ship.p4kUuid(), ship.p4kDeletedAt());
  }

  /**
   * Maps a paint.
   *
   * @param paint the paint
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogShipPaintDto paint(@NotNull CatalogueShipFacts.Paint paint) {
    return new ExchangeCatalogShipPaintDto(paint.itemId(), paint.itemP4kUuid());
  }

  /**
   * Derives a ship type's source state.
   *
   * @param ship the ship type
   * @return its state
   */
  @NotNull
  static ExchangeCatalogRowState stateOf(@NotNull CatalogueShipFacts ship) {
    return new ExchangeCatalogRowState(
        ship.p4kUuid() != null,
        ship.p4kHiddenAt(),
        ship.p4kDeletedAt(),
        ship.scwikiKnown(),
        ship.scwikiDeletedAt(),
        ship.uexDeletedAt());
  }
}
