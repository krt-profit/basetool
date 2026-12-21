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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopItemDto;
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
 * The rows of the catalogue domain {@code shops} (REQ-CATX-027), a member-only domain: the member
 * variant carries every shop with its values, its starmap link and its item list, no UEX terminal
 * link and no price, and marks its corrected values (REQ-CATX-015); the public variant has no rows.
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogShopRows implements ExchangeCatalogRowSource {

  /** Orders the shops by their id's text. */
  static final Comparator<CatalogueShopFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  /** The p4kx paths of the scalar columns, each with the row's pointer. */
  private static final Map<String, String> COLUMNS =
      Map.ofEntries(
          Map.entry("entityGuid", "/entityGuid"),
          Map.entry("system", "/starSystem"),
          Map.entry("entityName", "/entityName"),
          Map.entry("registryName", "/registryName"),
          Map.entry("location", "/locationName"),
          Map.entry("starmapObjectGuid", "/starmapObjectGuid"),
          Map.entry("kind", "/kind"),
          Map.entry("brand", "/brand"),
          Map.entry("commodityExchange", "/commodityExchange"),
          Map.entry("inventory", "/inventory"));

  /** The p4kx path of the item list, corrected one entry at a time and marked as a whole. */
  private static final String ITEM_GUIDS = "itemGuids";

  /** The row's pointer of the item list. */
  private static final String ITEMS_POINTER = "/items";

  private final CatalogueShopReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.SHOPS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    return switch (variant) {
      case MEMBER -> memberRows();
      case PUBLIC -> List.of();
    };
  }

  /**
   * Builds the member rows, ordered by id text.
   *
   * @return the rows
   */
  @NotNull
  private List<ExchangeCatalogShopDto> memberRows() {
    List<CatalogueShopFacts> sorted = new ArrayList<>(reader.allShops());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.SHOP);
    return sorted.stream().map(shop -> memberRow(shop, byRecord)).toList();
  }

  /**
   * Maps a shop to its member row.
   *
   * @param shop the shop
   * @param byRecord the corrections of the shop records by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogShopDto memberRow(
      @NotNull CatalogueShopFacts shop, @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state =
        new ExchangeCatalogRowState(
            true, shop.p4kHiddenAt(), shop.p4kDeletedAt(), false, null, null);
    ExchangeCatalogRetiredDto retired = state.retired();
    List<CatalogueShopFacts.Item> items = shop.items();
    return new ExchangeCatalogShopDto(
        shop.id(),
        shop.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        shop.key(),
        shop.entityGuid(),
        shop.entityName(),
        shop.registryName(),
        shop.starSystem(),
        shop.locationName(),
        ExchangeCatalogShopKind.wireNameOf(shop.kind()),
        shop.brand(),
        shop.commodityExchange(),
        shop.inventory(),
        shop.starmapObjectId(),
        shop.starmapObjectP4kUuid(),
        items == null
            ? null
            : items.stream()
                .map(item -> new ExchangeCatalogShopItemDto(item.itemId(), item.itemP4kUuid()))
                .toList(),
        ExchangeCatalogCorrections.member(
            ExchangeCatalogCorrections.of(byRecord, shop.p4kUuid(), shop.p4kDeletedAt()),
            ExchangeCatalogShopRows::pointerOf));
  }

  /**
   * Places a correction of a P4K shop record in the member row: a column, or an entry of the item
   * list, which marks the whole list. Any other path is not placed.
   *
   * @param correction the correction
   * @return the field's JSON Pointer, or {@code null} when the row does not carry it
   */
  @Nullable
  private static String pointerOf(@NotNull CatalogueCorrection correction) {
    if (correction.index() != null) {
      return ITEM_GUIDS.equals(correction.exportPath()) ? ITEMS_POINTER : null;
    }
    return COLUMNS.get(correction.exportPath());
  }
}
