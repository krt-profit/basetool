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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A shop of a place: a UEX terminal that sells something other than commodities together with the
 * game's shops linked to it, or a shop of the game without such a terminal (REQ-MAP-018). A shop
 * linked to a commodity terminal belongs to the place's trade.
 *
 * @param id the terminal, or the shop without one
 * @param name the name members read
 * @param kind the kind of the game's shop, e.g. {@code WEAPON}, or {@code null}
 * @param terminalKind what its terminal is for, or {@code null} without one
 * @param shopIds the game's shops that belong to it
 */
record StarmapShop(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String kind,
    @Nullable MapTerminalKind terminalKind,
    @NotNull @Unmodifiable List<UUID> shopIds) {

  /** The order of the shops of a place, the same on every read. */
  private static final Comparator<StarmapShop> BY_NAME =
      Comparator.comparing(StarmapShop::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(StarmapShop::name)
          .thenComparing(StarmapShop::id);

  /** Copies the list. */
  StarmapShop {
    shopIds = List.copyOf(shopIds);
  }

  /**
   * Lists the shops of a place.
   *
   * @param place the place
   * @return its shops by name
   */
  @NotNull
  @Unmodifiable
  static List<StarmapShop> at(@NotNull MapObjectFacts place) {
    Map<UUID, MapTerminalKind> kinds =
        place.terminals().stream()
            .collect(Collectors.toMap(MapTerminalFacts::id, MapTerminalFacts::kind));
    Function<MapShopFacts, MapTerminalKind> kindOf =
        shop -> shop.terminalId() == null ? null : kinds.get(shop.terminalId());
    Map<UUID, List<MapShopFacts>> byTerminal =
        place.shops().stream()
            .filter(shop -> isShop(kindOf.apply(shop)))
            .collect(Collectors.groupingBy(MapShopFacts::terminalId));
    Stream<StarmapShop> terminals =
        place.terminals().stream()
            .filter(terminal -> isShop(terminal.kind()))
            .map(terminal -> of(terminal, byTerminal.getOrDefault(terminal.id(), List.of())));
    Stream<StarmapShop> others =
        place.shops().stream()
            .filter(shop -> {
              MapTerminalKind kind = kindOf.apply(shop);
              return !isShop(kind) && kind != MapTerminalKind.COMMODITY;
            })
            .map(shop ->
                new StarmapShop(shop.id(), shop.name(), shop.kind(), null, List.of(shop.id())));
    return Stream.concat(terminals, others).sorted(BY_NAME).toList();
  }

  /**
   * Whether a shop's items are listed.
   *
   * @param terminal the kind of its shown terminal, or {@code null} without one
   * @return {@code true} unless its terminal trades commodities, fuel or vehicles
   */
  static boolean listsItems(@Nullable MapTerminalKind terminal) {
    return switch (terminal) {
      case ITEM, REFINERY, OTHER -> true;
      case COMMODITY, FUEL, VEHICLE_DEALER, VEHICLE_RENTAL -> false;
      case null -> true;
    };
  }

  /**
   * Tells where its items are listed.
   *
   * @return the lists, or {@code null} for a shop that shows by name only
   */
  @Nullable
  MapShopStock stock() {
    if (terminalKind == null) {
      return new MapShopStock(id, null, shopIds);
    }
    return terminalKind == MapTerminalKind.ITEM ? new MapShopStock(id, id, shopIds) : null;
  }

  @NotNull
  private static StarmapShop of(
      @NotNull MapTerminalFacts terminal, @NotNull List<MapShopFacts> shops) {
    return new StarmapShop(
        terminal.id(),
        terminal.name(),
        shops.stream().map(MapShopFacts::kind).filter(Objects::nonNull).findFirst().orElse(null),
        terminal.kind(),
        shops.stream().map(MapShopFacts::id).toList());
  }

  /**
   * Whether a terminal is a shop.
   *
   * @param kind what the terminal is for, or {@code null} without one
   * @return {@code true} when it sells or rents something other than commodities
   */
  private static boolean isShop(@Nullable MapTerminalKind kind) {
    return switch (kind) {
      case ITEM, FUEL, VEHICLE_DEALER, VEHICLE_RENTAL -> true;
      case COMMODITY, REFINERY, OTHER -> false;
      case null -> false;
    };
  }
}
