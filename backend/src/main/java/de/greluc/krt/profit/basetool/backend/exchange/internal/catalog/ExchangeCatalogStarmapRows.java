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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectPublicDto;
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
 * The rows of the catalogue domain {@code starmap} (REQ-CATX-026): the member variant carries every
 * starmap object with every value, its English name read through {@link CatalogueDisplayNameReader}
 * (ADR-0468) and whether the Basetool's starmap shows it, the public variant each value only when
 * the unencrypted game data attests it, no name, and only objects no admin hid with at least one
 * such value; each variant marks the corrected values it delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogStarmapRows implements ExchangeCatalogRowSource {

  /** Orders the objects by their id's text. */
  static final Comparator<CatalogueStarmapObjectFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueStarmapReader reader;
  private final CatalogueCorrectionReader corrections;
  private final CatalogueDisplayNameReader names;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.STARMAP;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.STARMAP_OBJECT);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueStarmapObjectFacts> sorted = new ArrayList<>(reader.allStarmapObjects());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.STARMAP_OBJECT);
    return switch (variant) {
      case MEMBER -> {
        Map<UUID, String> objectNames = names.starmapNames();
        yield sorted.stream()
            .map(object -> memberRow(object, objectNames.get(object.p4kUuid()), byRecord))
            .toList();
      }
      case PUBLIC ->
          sorted.stream()
              .map(object -> publicRow(object, byRecord))
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Maps a starmap object to its member row, every value whatever its origin.
   *
   * @param object the starmap object
   * @param name the object's English name, or {@code null} when it has none
   * @param byRecord the corrections of the starmap records by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogStarmapObjectDto memberRow(
      @NotNull CatalogueStarmapObjectFacts object,
      @Nullable String name,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(object);
    return new ExchangeCatalogStarmapObjectDto(
        object.id(),
        object.p4kUuid(),
        state.retired(),
        object.visible(),
        state.sources(),
        object.className().value(),
        object.recordPath().value(),
        name,
        object.type().value(),
        object.parentId().value(),
        object.parentP4kUuid(),
        object.starSystem().value(),
        object.positionX().value(),
        object.positionY().value(),
        object.positionZ().value(),
        object.storageSlots().value(),
        object.storageVisibleToPlayer().value(),
        object.storageLawful().value(),
        object.storageImpoundLocation().value(),
        object.storageInventoryId().value(),
        object.storageInventoryP4kUuid(),
        ExchangeCatalogCorrections.member(
            records(object, byRecord),
            new ExchangeCatalogStarmapCorrectionPlacement(object, false)));
  }

  /**
   * Maps a starmap object to its public row: none for an object an admin or a review hid or a
   * source other than the P4K deletion retired, or for an object without a single unencrypted
   * value. The correction markers never make a row public.
   *
   * @param object the starmap object
   * @param byRecord the corrections of the starmap records by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogStarmapObjectPublicDto> publicRow(
      @NotNull CatalogueStarmapObjectFacts object,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(object);
    if (object.adminHidden()
        || state.withheldFromPublic()
        || columns(object).noneMatch(CatalogueAttested::unencrypted)) {
      return Optional.empty();
    }
    boolean parentPublic = object.parentId().unencrypted();
    boolean inventoryPublic = object.storageInventoryId().unencrypted();
    return Optional.of(
        new ExchangeCatalogStarmapObjectPublicDto(
            object.id(),
            object.p4kUuid(),
            state.retired(),
            object.className().unencryptedValue(),
            object.recordPath().unencryptedValue(),
            object.type().unencryptedValue(),
            object.parentId().unencryptedValue(),
            parentPublic ? object.parentP4kUuid() : null,
            object.starSystem().unencryptedValue(),
            object.positionX().unencryptedValue(),
            object.positionY().unencryptedValue(),
            object.positionZ().unencryptedValue(),
            object.storageSlots().unencryptedValue(),
            object.storageVisibleToPlayer().unencryptedValue(),
            object.storageLawful().unencryptedValue(),
            object.storageImpoundLocation().unencryptedValue(),
            object.storageInventoryId().unencryptedValue(),
            inventoryPublic ? object.storageInventoryP4kUuid() : null,
            ExchangeCatalogCorrections.publicOf(
                records(object, byRecord),
                new ExchangeCatalogStarmapCorrectionPlacement(object, true))));
  }

  /**
   * Lists the attested columns a public row can carry.
   *
   * @param object the starmap object
   * @return the columns with their origins
   */
  @NotNull
  private static Stream<CatalogueAttested<?>> columns(@NotNull CatalogueStarmapObjectFacts object) {
    return Stream.of(
        object.className(),
        object.recordPath(),
        object.type(),
        object.parentId(),
        object.starSystem(),
        object.positionX(),
        object.positionY(),
        object.positionZ(),
        object.storageSlots(),
        object.storageVisibleToPlayer(),
        object.storageLawful(),
        object.storageImpoundLocation(),
        object.storageInventoryId());
  }

  /**
   * Reads the corrections of a starmap object's record.
   *
   * @param object the starmap object
   * @param byRecord the corrections of the starmap records by GUID
   * @return the record's corrections the variants may mark
   */
  @NotNull
  private static List<CatalogueCorrection> records(
      @NotNull CatalogueStarmapObjectFacts object,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    return ExchangeCatalogCorrections.of(byRecord, object.p4kUuid(), object.p4kDeletedAt());
  }

  /**
   * Derives a starmap object's source state; only the P4K knows a starmap object.
   *
   * @param object the starmap object
   * @return its state
   */
  @NotNull
  static ExchangeCatalogRowState stateOf(@NotNull CatalogueStarmapObjectFacts object) {
    return new ExchangeCatalogRowState(
        true, object.p4kHiddenAt(), object.p4kDeletedAt(), false, null, null);
  }
}
