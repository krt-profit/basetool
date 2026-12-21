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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemMountFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemStatValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemMountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemStatDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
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
 * The rows of the catalogue domain {@code items} (REQ-CATX-013): the member variant carries every
 * row with every value, the public variant each value only when the unencrypted game data attests
 * it and only rows with at least one such value; each variant marks the corrected values it
 * delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogItemRows implements ExchangeCatalogRowSource {

  /** Orders the items by their id's text. */
  private static final Comparator<CatalogueItemFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueItemReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.ITEMS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.ITEM);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueItemFacts> sorted = new ArrayList<>(reader.allItems());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.ITEM);
    return switch (variant) {
      case MEMBER ->
          sorted.stream().map(item -> memberRow(item, correctionsOf(byRecord, item))).toList();
      case PUBLIC ->
          sorted.stream()
              .map(item -> publicRow(item, correctionsOf(byRecord, item)))
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Reads the corrections an item's row may mark.
   *
   * @param byRecord the corrections by record GUID
   * @param item the item
   * @return the corrections of its P4K record, empty while the P4K deletion retired it
   */
  @NotNull
  private static List<CatalogueCorrection> correctionsOf(
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord, @NotNull CatalogueItemFacts item) {
    return ExchangeCatalogCorrections.of(byRecord, item.p4kUuid(), item.p4kDeletedAt());
  }

  /**
   * Maps an item to its member row, every value whatever its origin.
   *
   * @param item the item
   * @param itemCorrections the corrections of its P4K record
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogItemDto memberRow(
      @NotNull CatalogueItemFacts item, @NotNull List<CatalogueCorrection> itemCorrections) {
    ExchangeCatalogRowState state = stateOf(item);
    ExchangeCatalogRetiredDto retired = state.retired();
    ExchangeCatalogItemCorrectionPlacement placement =
        new ExchangeCatalogItemCorrectionPlacement(
            item,
            false,
            item.stats(),
            item.defaultMounts(),
            true,
            new ExchangeCatalogItemPortPlacement(item.ports(), item.ports(), true));
    return new ExchangeCatalogItemDto(
        item.id(),
        item.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        item.className().value(),
        item.name().value(),
        item.manufacturerId().value(),
        item.manufacturerP4kUuid(),
        item.type().value(),
        item.subType().value(),
        item.size().value(),
        item.grade().value(),
        item.itemClass().value(),
        item.mass().value(),
        item.kind(),
        item.unobtainableSince(),
        item.stats().stream().map(ExchangeCatalogItemRows::stat).toList(),
        item.defaultLoadout().stream().map(ExchangeCatalogItemRows::memberPort).toList(),
        item.defaultMounts().stream().map(ExchangeCatalogItemRows::mount).toList(),
        item.ports().stream().map(ExchangeCatalogItemRows::memberDeclaredPort).toList(),
        item.tags(),
        item.requiredTags(),
        ExchangeCatalogCorrections.member(itemCorrections, placement));
  }

  /**
   * Maps an item to its public row: none for a row a review hid or a source other than the P4K
   * deletion retired, or for a row without a single unencrypted value. The correction markers never
   * make a row public.
   *
   * @param item the item
   * @param itemCorrections the corrections of its P4K record
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogItemPublicDto> publicRow(
      @NotNull CatalogueItemFacts item, @NotNull List<CatalogueCorrection> itemCorrections) {
    ExchangeCatalogRowState state = stateOf(item);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    boolean manufacturerPublic = item.manufacturerId().unencrypted();
    boolean tagsPublic = item.tagOrigin() == P4kValueOrigin.UNENCRYPTED;
    List<CatalogueItemStatValue> stats =
        item.stats().stream().filter(ExchangeCatalogItemRows::publicStat).toList();
    List<CatalogueItemMountFacts> mounts =
        item.defaultMounts().stream()
            .filter(mount -> mount.origin() == P4kValueOrigin.UNENCRYPTED)
            .toList();
    List<CatalogueItemPortFacts> declaredPorts =
        item.ports().stream().filter(port -> port.origin() == P4kValueOrigin.UNENCRYPTED).toList();
    ExchangeCatalogItemCorrectionPlacement placement =
        new ExchangeCatalogItemCorrectionPlacement(
            item,
            true,
            stats,
            mounts,
            tagsPublic,
            new ExchangeCatalogItemPortPlacement(item.ports(), declaredPorts, false));
    ExchangeCatalogItemPublicDto row =
        new ExchangeCatalogItemPublicDto(
            item.id(),
            item.p4kUuid(),
            state.retired(),
            publicValue(item.className()),
            publicValue(item.manufacturerId()),
            manufacturerPublic ? item.manufacturerP4kUuid() : null,
            publicValue(item.type()),
            publicValue(item.subType()),
            publicValue(item.size()),
            publicValue(item.grade()),
            publicValue(item.itemClass()),
            publicValue(item.mass()),
            stats.stream().map(ExchangeCatalogItemRows::stat).toList(),
            item.defaultLoadout().stream()
                .filter(port -> port.origin() == P4kValueOrigin.UNENCRYPTED)
                .map(ExchangeCatalogItemRows::publicPort)
                .toList(),
            mounts.stream().map(ExchangeCatalogItemRows::mount).toList(),
            declaredPorts.stream().map(ExchangeCatalogItemRows::publicDeclaredPort).toList(),
            tagsPublic ? item.tags() : List.of(),
            tagsPublic ? item.requiredTags() : List.of(),
            ExchangeCatalogCorrections.publicOf(itemCorrections, placement));
    return hasPublicValue(item, row) ? Optional.of(row) : Optional.empty();
  }

  /**
   * Tells whether a public row carries at least one value the unencrypted game data attests.
   *
   * @param item the item
   * @param row its public row
   * @return {@code true} when a column, stat, loadout port, mount, declared port or tag is attested
   *     as unencrypted
   */
  private static boolean hasPublicValue(
      @NotNull CatalogueItemFacts item, @NotNull ExchangeCatalogItemPublicDto row) {
    boolean columnPublic =
        Stream.of(
                item.className(),
                item.manufacturerId(),
                item.type(),
                item.subType(),
                item.size(),
                item.grade(),
                item.itemClass(),
                item.mass())
            .anyMatch(CatalogueAttested::unencrypted);
    return columnPublic
        || !row.stats().isEmpty()
        || !row.defaultLoadout().isEmpty()
        || !row.defaultMounts().isEmpty()
        || !row.ports().isEmpty()
        || !row.tags().isEmpty()
        || !row.requiredTags().isEmpty();
  }

  /**
   * Returns a value only when the unencrypted game data attests it.
   *
   * @param attested the value with its origin
   * @param <T> the value's type
   * @return the value, or {@code null} when its origin is not unencrypted
   */
  @Nullable
  private static <T> T publicValue(@NotNull CatalogueAttested<T> attested) {
    return attested.unencryptedValue();
  }

  /**
   * Tells whether a stat value is a P4K value attested as unencrypted.
   *
   * @param stat the stat value
   * @return {@code true} when it may enter the public variant
   */
  private static boolean publicStat(@NotNull CatalogueItemStatValue stat) {
    return stat.origin() == P4kValueOrigin.UNENCRYPTED
        && GameItemStatSource.P4K.name().equals(stat.source());
  }

  /**
   * Maps a stat value.
   *
   * @param stat the stat value
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogItemStatDto stat(@NotNull CatalogueItemStatValue stat) {
    return new ExchangeCatalogItemStatDto(stat.property(), stat.value());
  }

  /**
   * Maps a loadout port to its member form.
   *
   * @param port the port
   * @return its wire form with the flags
   */
  @NotNull
  private static ExchangeCatalogLoadoutPortDto memberPort(@NotNull CatalogueLoadoutPortFacts port) {
    return new ExchangeCatalogLoadoutPortDto(
        port.path(),
        port.minSize(),
        port.maxSize(),
        port.types(),
        port.flags(),
        port.itemId(),
        port.itemGuid());
  }

  /**
   * Maps a loadout port to its public form.
   *
   * @param port the port
   * @return its wire form without the flags
   */
  @NotNull
  private static ExchangeCatalogLoadoutPortPublicDto publicPort(
      @NotNull CatalogueLoadoutPortFacts port) {
    return new ExchangeCatalogLoadoutPortPublicDto(
        port.path(), port.minSize(), port.maxSize(), port.types(), port.itemId(), port.itemGuid());
  }

  /**
   * Maps a declared port to its member form.
   *
   * @param port the port
   * @return its wire form with the flags
   */
  @NotNull
  private static ExchangeCatalogItemPortDefinitionDto memberDeclaredPort(
      @NotNull CatalogueItemPortFacts port) {
    return new ExchangeCatalogItemPortDefinitionDto(
        port.container(),
        port.ordinal(),
        port.name(),
        port.minSize(),
        port.maxSize(),
        port.types(),
        port.flags(),
        port.portTags(),
        port.requiredTags());
  }

  /**
   * Maps a declared port to its public form.
   *
   * @param port the port
   * @return its wire form without the flags
   */
  @NotNull
  private static ExchangeCatalogItemPortDefinitionPublicDto publicDeclaredPort(
      @NotNull CatalogueItemPortFacts port) {
    return new ExchangeCatalogItemPortDefinitionPublicDto(
        port.container(),
        port.ordinal(),
        port.name(),
        port.minSize(),
        port.maxSize(),
        port.types(),
        port.portTags(),
        port.requiredTags());
  }

  /**
   * Maps a default mount.
   *
   * @param mount the mount
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogItemMountDto mount(@NotNull CatalogueItemMountFacts mount) {
    return new ExchangeCatalogItemMountDto(mount.vehicleGuid(), mount.editable(), mount.fixed());
  }

  /**
   * Derives an item's source state; the SC Wiki knows an item it ever synced.
   *
   * @param item the item
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueItemFacts item) {
    return new ExchangeCatalogRowState(
        item.p4kUuid() != null,
        item.p4kHiddenAt(),
        item.p4kDeletedAt(),
        item.scwikiSyncedAt() != null,
        item.scwikiDeletedAt(),
        item.uexDeletedAt());
  }
}
