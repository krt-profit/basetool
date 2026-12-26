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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPaintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the kinds that need no join: {@code definitions.manufacturers}, {@code shops}, {@code
 * paints} and {@code shipStoreSlugs}.
 */
final class P4kReducedListings {

  /** The manufacturers. */
  static final String MANUFACTURERS = "definitions.manufacturers";

  /** The shops. */
  static final String SHOPS = "shops";

  /** The paints with the ships they fit. */
  static final String PAINTS = "paints";

  /** The field of a paint row holding the paint item's GUID. */
  static final String PAINT_ITEM = "itemGuid";

  /** The RSI store slugs of the ships. */
  static final String STORE_SLUGS = "shipStoreSlugs";

  /** The field of a store slug row holding the GUID of its ship. */
  static final String SHIP_GUID = "shipGuid";

  /** The field of a store slug row telling that its ship no longer exists. */
  static final String RETIRED = "retired";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(MANUFACTURERS, SHOPS, PAINTS, STORE_SLUGS);

  private final List<Function<P4kReducedTexts, P4kManufacturerDto>> manufacturers =
      new ArrayList<>();
  private final List<P4kShopDto> shops = new ArrayList<>();
  private final List<P4kPaintDto> paints = new ArrayList<>();
  private final List<P4kShipStoreSlug> storeSlugs = new ArrayList<>();

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case MANUFACTURERS -> manufacturers.add(manufacturer(row));
      case SHOPS -> shops.add(shop(row));
      case PAINTS -> paints.add(paint(row));
      case STORE_SLUGS ->
          storeSlugs.add(
              new P4kShipStoreSlug(
                  P4kReducedPledges.rsiId(row),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.SLUG)),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.STORE_NAME)),
                  P4kReducedCells.guid(row.get(SHIP_GUID)),
                  retired(row),
                  P4kReducedPledges.gaps(
                      row, P4kShipStorePledge.SLUG, P4kShipStorePledge.STORE_NAME)));
      default -> throw new IllegalArgumentException("Not a listing dataset: " + path);
    }
  }

  /**
   * Builds the manufacturers in catalogue order.
   *
   * @param texts the text tables
   * @return the manufacturers
   */
  @NotNull
  List<P4kManufacturerDto> manufacturers(@NotNull P4kReducedTexts texts) {
    return manufacturers.stream().map(manufacturer -> manufacturer.apply(texts)).toList();
  }

  /**
   * Returns the shops in catalogue order.
   *
   * @return the shops
   */
  @NotNull
  List<P4kShopDto> shops() {
    return List.copyOf(shops);
  }

  /**
   * Returns the paints in catalogue order.
   *
   * @return the paints
   */
  @NotNull
  List<P4kPaintDto> paints() {
    return List.copyOf(paints);
  }

  /**
   * Returns the store slugs in catalogue order.
   *
   * @return the store slugs
   */
  @NotNull
  List<P4kShipStoreSlug> storeSlugs() {
    return List.copyOf(storeSlugs);
  }

  /**
   * Reads a manufacturer row, its texts resolved later.
   *
   * @param row the row
   * @return the manufacturer once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kManufacturerDto> manufacturer(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("guid"));
    String className = P4kReducedCells.text(row.get("className"));
    String recordPath = P4kReducedCells.text(row.get("recordPath"));
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> code = P4kReducedCells.sourcedText(row.get("code"));
    JsonNode localization = row.get("localization");
    P4kSourced<String> nameId =
        P4kReducedCells.sourcedIn(localization, "name", P4kReducedCells::sourcedText);
    P4kSourced<String> descriptionId =
        P4kReducedCells.sourcedIn(localization, "description", P4kReducedCells::sourcedText);
    return texts ->
        new P4kManufacturerDto(
            guid,
            className,
            recordPath,
            identityOrigin,
            texts.resolve(nameId),
            texts.resolve(descriptionId),
            code);
  }

  /**
   * Reads a paint row, whose values are plain JSON with their markers in {@code fieldOrigins}.
   *
   * @param row the row
   * @return the paint
   */
  @NotNull
  private static P4kPaintDto paint(@NotNull JsonNode row) {
    return new P4kPaintDto(
        P4kReducedCells.text(row.get(PAINT_ITEM)),
        P4kReducedCells.fieldOrigin(row, "/" + PAINT_ITEM),
        shipGuids(row));
  }

  /**
   * Reads the ships of a paint row. An entry that is no GUID names a ship nobody can tell.
   *
   * @param row the row
   * @return the GUIDs, each with its origin; a gap when the row states no list or an entry of it
   *     cannot be read
   */
  @NotNull
  private static P4kSourced<List<P4kSourced<String>>> shipGuids(@NotNull JsonNode row) {
    return P4kReducedEntry.readList(
        row.get("shipGuids"),
        entry -> {
          String pointer = "/shipGuids/" + entry.place();
          String guid =
              entry.required(cell ->
                  P4kReducedCells.withFieldOrigin(P4kReducedCells.sourcedGuid(cell), row, pointer));
          return P4kSourced.of(guid, P4kReducedCells.fieldOrigin(row, pointer));
        });
  }

  /**
   * Reads whether the ship of a store slug row no longer exists.
   *
   * @param row the row
   * @return the flag, {@code true} for one that cannot be read, so the row binds no ship
   */
  @Nullable
  private static Boolean retired(@NotNull JsonNode row) {
    P4kSourced<Boolean> retired = P4kReducedCells.sourcedBool(row.get(RETIRED));
    return retired.gap() == P4kGap.UNREADABLE ? Boolean.TRUE : retired.value();
  }

  /**
   * Reads a shop row.
   *
   * @param row the row
   * @return the shop
   */
  @NotNull
  private static P4kShopDto shop(@NotNull JsonNode row) {
    return new P4kShopDto(
        P4kReducedCells.text(row.get("key")),
        P4kReducedCells.origin(row.get("key")),
        P4kReducedCells.sourcedGuid(row.get("entityGuid")),
        P4kReducedCells.sourcedText(row.get("system")),
        P4kReducedCells.sourcedText(row.get("entityName")),
        P4kReducedCells.sourcedText(row.get("registryName")),
        P4kReducedCells.sourcedText(row.get("location")),
        P4kReducedCells.sourcedLink(row.get("starmapObjectGuid")),
        P4kReducedCells.sourcedText(row.get("kind")),
        P4kReducedCells.sourcedText(row.get("brand")),
        P4kReducedCells.sourcedBool(row.get("commodityExchange")),
        P4kReducedCells.sourcedText(row.get("inventory")),
        P4kReducedLists.sourcedGuids(row.get("itemGuids")),
        P4kReducedLists.texts(row.get("containers")).value());
  }
}
