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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reads the UEX ids and places a route's answer names, all at once. */
@Component
@RequiredArgsConstructor
class TradeRouteNameReader {

  private final CatalogueTradeReferenceReader references;
  private final TradeRoutePlaces places;

  /**
   * Maps an answer.
   *
   * @param mapping the mapping; it runs twice, first to collect what is to be named
   * @param <T> what it maps to
   * @return the mapped answer
   */
  @NotNull
  @Transactional(readOnly = true)
  public <T> T named(@NotNull Function<TradeRouteNames, T> mapping) {
    Collected asked = new Collected();
    T _ = mapping.apply(asked);
    Map<UUID, CatalogueTradeTerminal> terminals = references.terminals(asked.terminals);
    Map<UUID, CatalogueTradeName> commodities =
        references.names(CatalogueTradeKind.COMMODITY, asked.commodities);
    Map<UUID, CatalogueTradePlace> objects = references.placesAt(asked.objects);
    Map<Object, TradeRoutePlaces.Site> sites = new HashMap<>();
    asked.stops.forEach(stop -> sites.put(stop, siteOf(stop, terminals.get(stop.terminalId()))));
    asked.objects.forEach(id -> sites.put(id, new TradeRoutePlaces.Site(objects.get(id), id)));
    return mapping.apply(new Known(terminals, commodities, places.of(sites)));
  }

  @NotNull
  private static TradeRoutePlaces.Site siteOf(
      @NotNull Stop stop, @Nullable CatalogueTradeTerminal terminal) {
    return new TradeRoutePlaces.Site(
        terminal == null ? new CatalogueTradePlace(stop.name(), null, null) : terminal.place(),
        stop.starmapObjectId());
  }

  /**
   * The place of a stop.
   *
   * @param terminalId the terminal
   * @param starmapObjectId the starmap object it is linked to, or {@code null}
   * @param name the name the route carries
   */
  private record Stop(
      @NotNull UUID terminalId, @Nullable UUID starmapObjectId, @NotNull String name) {}

  /** Collects what an answer names. */
  private static final class Collected implements TradeRouteNames {

    private final Set<UUID> terminals = new HashSet<>();
    private final Set<UUID> commodities = new HashSet<>();
    private final Set<UUID> objects = new HashSet<>();
    private final Set<Stop> stops = new HashSet<>();

    @NotNull
    @Override
    public ExchangeTradeNamedDto terminal(@NotNull UUID id, @NotNull String name) {
      terminals.add(id);
      return new ExchangeTradeNamedDto(id, null, name);
    }

    @Nullable
    @Override
    public ExchangeTradeNamedDto terminal(@NotNull UUID id) {
      terminals.add(id);
      return null;
    }

    @NotNull
    @Override
    public ExchangeTradeNamedDto commodity(@NotNull UUID id, @NotNull String name) {
      commodities.add(id);
      return new ExchangeTradeNamedDto(id, null, name);
    }

    @Nullable
    @Override
    public ExchangeTradeNamedDto commodity(@NotNull UUID id) {
      commodities.add(id);
      return null;
    }

    @NotNull
    @Override
    public ExchangeTradePlaceDto placeOf(
        @NotNull UUID terminalId, @Nullable UUID starmapObjectId, @NotNull String name) {
      terminals.add(terminalId);
      stops.add(new Stop(terminalId, starmapObjectId, name));
      return new ExchangeTradePlaceDto(name, null, null, null);
    }

    @Nullable
    @Override
    public ExchangeTradePlaceDto place(@NotNull UUID starmapObjectId) {
      objects.add(starmapObjectId);
      return null;
    }
  }

  /**
   * Names what was read.
   *
   * @param terminals the terminals by id
   * @param commodities the commodities by id
   * @param places the places by {@link Stop} or starmap object
   */
  private record Known(
      @NotNull Map<UUID, CatalogueTradeTerminal> terminals,
      @NotNull Map<UUID, CatalogueTradeName> commodities,
      @NotNull Map<Object, ExchangeTradePlaceDto> places)
      implements TradeRouteNames {

    @NotNull
    @Override
    public ExchangeTradeNamedDto terminal(@NotNull UUID id, @NotNull String name) {
      CatalogueTradeTerminal known = terminals.get(id);
      return new ExchangeTradeNamedDto(
          id, known == null ? null : known.uexId(), ExchangeNames.cut(name));
    }

    @Nullable
    @Override
    public ExchangeTradeNamedDto terminal(@NotNull UUID id) {
      CatalogueTradeTerminal known = terminals.get(id);
      return known == null
          ? null
          : new ExchangeTradeNamedDto(id, known.uexId(), ExchangeNames.cut(known.name()));
    }

    @NotNull
    @Override
    public ExchangeTradeNamedDto commodity(@NotNull UUID id, @NotNull String name) {
      CatalogueTradeName known = commodities.get(id);
      return new ExchangeTradeNamedDto(
          id, known == null ? null : known.uexId(), ExchangeNames.cut(name));
    }

    @Nullable
    @Override
    public ExchangeTradeNamedDto commodity(@NotNull UUID id) {
      CatalogueTradeName known = commodities.get(id);
      return known == null
          ? null
          : new ExchangeTradeNamedDto(id, known.uexId(), ExchangeNames.cut(known.name()));
    }

    @NotNull
    @Override
    public ExchangeTradePlaceDto placeOf(
        @NotNull UUID terminalId, @Nullable UUID starmapObjectId, @NotNull String name) {
      return Objects.requireNonNull(places.get(new Stop(terminalId, starmapObjectId, name)));
    }

    @Nullable
    @Override
    public ExchangeTradePlaceDto place(@NotNull UUID starmapObjectId) {
      return places.get(starmapObjectId);
    }
  }
}
