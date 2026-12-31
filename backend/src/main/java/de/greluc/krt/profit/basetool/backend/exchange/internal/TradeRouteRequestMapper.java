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
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeAvoidancesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeCommodityFiltersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeConnectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeKindMinutesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeOfferFiltersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradePlaceFiltersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeShipEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeStopTimesDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MonitoringFilter;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Maps the request of a client to the route tool's and back (REQ-TXCH-012). */
@Component
@RequiredArgsConstructor
class TradeRouteRequestMapper {

  private static final String SHIPS = "/ships";

  private final ExchangeGate gate;
  private final TradeRouteCatalogueReader catalogues;

  /**
   * Checks that the client may compute with the ships it names (REQ-TXCH-002).
   *
   * @param ships the ships, or {@code null} without any
   * @param caller the client's request
   * @throws de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException when it
   *     names a hangar ship without the capability to read the hangar
   */
  void requireShips(
      @Nullable List<ExchangeTradeShipEntryDto> ships, @NotNull Authentication caller) {
    if (ships != null && ships.stream().anyMatch(ship -> ship.hangarShip() != null)) {
      gate.requireFurther(ExchangeCapability.HANGAR_READ, caller);
    }
  }

  /**
   * Tells whether a request holds more than its shown form carries: a ship with the values it was
   * shared with.
   *
   * @param request the request
   * @return {@code true} when some ship has values of its own
   */
  static boolean hasFrozenShips(@NotNull RouteRequest request) {
    return request.ships().stream().anyMatch(ship -> ship.values() != null);
  }

  /**
   * Maps a client's request.
   *
   * @param asked the request
   * @param at the JSON pointer of the request in the body, empty for the whole body
   * @param references resolves its references
   * @param loadouts what the client may do with the member's loadouts
   * @return the route tool's request
   */
  @NotNull
  RouteRequest request(
      @NotNull ExchangeTradeRouteRequestDto asked,
      @NotNull String at,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    return new RouteRequest(
        ships(asked.ships(), at + SHIPS, references, loadouts),
        asked.maxStops(),
        Boolean.TRUE.equals(asked.roundTrip()),
        one(CatalogueTradeKind.TERMINAL, at + "/startTerminal", asked.startTerminal(), references),
        one(CatalogueTradeKind.TERMINAL, at + "/endTerminal", asked.endTerminal(), references),
        asked.objective(),
        asked.timeLimitMinutes(),
        asked.minimumProfit(),
        places(asked.places(), at + "/places", references),
        all(
            CatalogueTradeKind.TERMINAL,
            at + "/forcedTerminals",
            asked.forcedTerminals(),
            references),
        all(
            CatalogueTradeKind.TERMINAL,
            at + "/excludedTerminals",
            asked.excludedTerminals(),
            references),
        commodities(asked.commodities(), at + "/commodities", references),
        offers(asked.offers()),
        avoided(asked.avoided(), at + "/avoided", references),
        Objects.requireNonNullElse(asked.plannedRuns(), 1),
        stopTimes(asked.stopTimes()),
        Objects.requireNonNullElse(
            asked.safetyMarginPercent(), RouteRequestLimits.DEFAULT_SAFETY_MARGIN_PERCENT));
  }

  /**
   * Maps the ships of a client's request.
   *
   * @param ships the ships
   * @param at the JSON pointer of the list in the body
   * @param references resolves their references
   * @param loadouts what the client may do with the member's loadouts
   * @return the route tool's entries
   */
  @NotNull
  @Unmodifiable
  List<RouteShipEntry> ships(
      @NotNull List<ExchangeTradeShipEntryDto> ships,
      @NotNull String at,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    return IntStream.range(0, ships.size())
        .mapToObj(index -> ship(ships.get(index), at + "/" + index, references, loadouts))
        .toList();
  }

  @NotNull
  private RouteShipEntry ship(
      @NotNull ExchangeTradeShipEntryDto ship,
      @NotNull String at,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    UUID hangarShip = ship.hangarShip();
    return new RouteShipEntry(
        one(CatalogueTradeKind.SHIP_TYPE, at + "/shipType", ship.shipType(), references),
        ship.count(),
        hangarShip == null ? null : references.ownId(at + "/hangarShip", hangarShip),
        one(
            CatalogueTradeKind.QUANTUM_DRIVE,
            at + "/quantumDrive",
            ship.quantumDrive(),
            references),
        Objects.requireNonNullElse(ship.reservedScu(), 0),
        ship.startingCapital(),
        hangarShip == null && ship.loadout() == null
            ? null
            : located(loadouts.chosen(ship.loadout()), at + "/loadout/loadoutId", references),
        null);
  }

  /** Notes where the client names a stored loadout. */
  @NotNull
  private static RouteShipLoadout located(
      @NotNull RouteShipLoadout loadout,
      @NotNull String pointer,
      @NotNull TradeRouteReferences references) {
    if (loadout.loadoutId() != null) {
      UUID _ = references.ownId(pointer, loadout.loadoutId());
    }
    return loadout;
  }

  @NotNull
  private static RoutePlaceFilters places(
      @Nullable ExchangeTradePlaceFiltersDto asked,
      @NotNull String at,
      @NotNull TradeRouteReferences references) {
    return asked == null
        ? RoutePlaceFilters.DEFAULT
        : new RoutePlaceFilters(
            all(
                CatalogueTradeKind.STAR_SYSTEM,
                at + "/starSystems",
                asked.starSystems(),
                references),
            copyOr(asked.locationKinds(), RoutePlaceFilters.DEFAULT.locationKinds()),
            copyOr(asked.loadingModes(), RoutePlaceFilters.DEFAULT.loadingModes()),
            Boolean.TRUE.equals(asked.refuellingOnly()),
            Boolean.TRUE.equals(asked.armisticeOnly()),
            Objects.requireNonNullElse(asked.monitoring(), MonitoringFilter.ANY));
  }

  @NotNull
  private static RouteCommodityFilters commodities(
      @Nullable ExchangeTradeCommodityFiltersDto asked,
      @NotNull String at,
      @NotNull TradeRouteReferences references) {
    return asked == null
        ? RouteCommodityFilters.UNLIMITED
        : new RouteCommodityFilters(
            all(CatalogueTradeKind.CATEGORY, at + "/categories", asked.categories(), references),
            all(CatalogueTradeKind.COMMODITY, at + "/included", asked.included(), references),
            all(CatalogueTradeKind.COMMODITY, at + "/excluded", asked.excluded(), references),
            Boolean.TRUE.equals(asked.illegalAllowed()),
            Boolean.TRUE.equals(asked.warningAllowed()),
            0);
  }

  @Nullable
  private static RouteStopTimes stopTimes(@Nullable ExchangeTradeStopTimesDto asked) {
    return asked == null
        ? null
        : new RouteStopTimes(minutes(asked.stopOverheads()), minutes(asked.convoySurcharges()));
  }

  @NotNull
  private static KindMinutes minutes(@Nullable ExchangeTradeKindMinutesDto asked) {
    return asked == null
        ? KindMinutes.NONE
        : new KindMinutes(asked.spaceStation(), asked.outpost(), asked.city(), asked.other());
  }

  @NotNull
  private static RouteOfferFilters offers(@Nullable ExchangeTradeOfferFiltersDto asked) {
    return asked == null
        ? RouteOfferFilters.DEFAULT
        : new RouteOfferFilters(
            Boolean.TRUE.equals(asked.probablyAvailableOnly()),
            asked.maxDanger(),
            asked.maxBugs(),
            asked.minAvailabilityPercent());
  }

  @NotNull
  private static RouteAvoidances avoided(
      @Nullable ExchangeTradeAvoidancesDto asked,
      @NotNull String at,
      @NotNull TradeRouteReferences references) {
    if (asked == null) {
      return RouteAvoidances.DEFAULT;
    }
    List<ExchangeTradeConnectionDto> pairs =
        Objects.requireNonNullElse(asked.connections(), List.of());
    Set<AvoidedConnection> connections = new HashSet<>();
    for (int index = 0; index < pairs.size(); index++) {
      String pointer = at + "/connections/" + index;
      List<ExchangeTradeRefDto> systems = pairs.get(index).systems();
      connections.addAll(
          references.connections(
              pointer,
              references.idOf(
                  CatalogueTradeKind.STAR_SYSTEM, pointer + "/systems/0", systems.getFirst()),
              references.idOf(
                  CatalogueTradeKind.STAR_SYSTEM, pointer + "/systems/1", systems.getLast())));
    }
    return new RouteAvoidances(
        connections,
        all(CatalogueTradeKind.STAR_SYSTEM, at + "/starSystems", asked.starSystems(), references));
  }

  @Nullable
  private static UUID one(
      @NotNull CatalogueTradeKind kind,
      @NotNull String pointer,
      @Nullable ExchangeTradeRefDto reference,
      @NotNull TradeRouteReferences references) {
    return reference == null ? null : references.idOf(kind, pointer, reference);
  }

  @NotNull
  private static Set<UUID> all(
      @NotNull CatalogueTradeKind kind,
      @NotNull String pointer,
      @Nullable List<ExchangeTradeRefDto> asked,
      @NotNull TradeRouteReferences references) {
    Set<UUID> ids = new LinkedHashSet<>();
    if (asked != null) {
      for (int index = 0; index < asked.size(); index++) {
        ids.add(references.idOf(kind, pointer + "/" + index, asked.get(index)));
      }
    }
    return ids;
  }

  @NotNull
  private static <E> Set<E> copyOr(@Nullable List<E> values, @NotNull Set<E> fresh) {
    return values == null ? fresh : new LinkedHashSet<>(values);
  }

  /**
   * Maps the route tool's request to the form a client sends. The values a ship was shared with
   * have no place in it but for the drive ({@link #hasFrozenShips}).
   *
   * @param request the request
   * @param loadouts what the client may do with the member's loadouts
   * @return the same request, every reference by its Basetool id
   */
  @NotNull
  ExchangeTradeRouteRequestDto shown(
      @NotNull RouteRequest request, @NotNull TradeRouteLoadoutAccess loadouts) {
    RoutePlaceFilters places = request.places();
    RouteCommodityFilters commodities = request.commodities();
    RouteOfferFilters offers = request.offers();
    return new ExchangeTradeRouteRequestDto(
        request.ships().stream().map(ship -> shown(ship, loadouts)).toList(),
        request.maxStops(),
        request.roundTrip(),
        reference(request.startTerminalId()),
        reference(request.endTerminalId()),
        request.objective(),
        request.timeLimitMinutes(),
        request.minimumProfit(),
        new ExchangeTradePlaceFiltersDto(
            references(places.starSystemIds()),
            places.locationKinds().stream().sorted().toList(),
            places.loadingModes().stream().sorted().toList(),
            places.refuellingOnly(),
            places.armisticeOnly(),
            places.monitoring()),
        references(request.forcedTerminalIds()),
        references(request.excludedTerminalIds()),
        new ExchangeTradeCommodityFiltersDto(
            references(commodities.categoryIds()),
            references(commodities.includedIds()),
            references(commodities.excludedIds()),
            commodities.illegalAllowed(),
            commodities.warningAllowed()),
        new ExchangeTradeOfferFiltersDto(
            offers.probablyAvailableOnly(),
            offers.maxDanger(),
            offers.maxBugs(),
            offers.minAvailabilityPercent()),
        new ExchangeTradeAvoidancesDto(
            connections(request.avoided().connections()),
            references(request.avoided().starSystemIds())),
        request.plannedRuns(),
        shown(request.stopTimes()),
        request.safetyMarginPercent());
  }

  @Nullable
  private static ExchangeTradeStopTimesDto shown(@Nullable RouteStopTimes times) {
    return times == null
        ? null
        : new ExchangeTradeStopTimesDto(
            shown(times.stopOverheads()), shown(times.convoySurcharges()));
  }

  @NotNull
  private static ExchangeTradeKindMinutesDto shown(@NotNull KindMinutes minutes) {
    return new ExchangeTradeKindMinutesDto(
        minutes.spaceStation(), minutes.city(), minutes.outpost(), minutes.other());
  }

  @NotNull
  private static ExchangeTradeShipEntryDto shown(
      @NotNull RouteShipEntry ship, @NotNull TradeRouteLoadoutAccess loadouts) {
    RouteShipLoadout loadout = loadouts.shown(ship);
    return new ExchangeTradeShipEntryDto(
        reference(ship.shipTypeId()),
        ship.count(),
        ship.hangarShipId(),
        reference(driveOf(ship)),
        ship.reservedScu(),
        ship.startingCapital(),
        loadout == null
            ? null
            : new ExchangeTradeShipLoadoutDto(loadout.kind(), loadout.loadoutId()));
  }

  /** Names the drive a ship flies with; a chosen one counts before the one it was shared with. */
  @Nullable
  private static UUID driveOf(@NotNull RouteShipEntry ship) {
    RouteShipValues values = ship.values();
    RouteShipDrive frozen = values == null ? null : values.drive();
    return ship.quantumDriveId() != null || frozen == null
        ? ship.quantumDriveId()
        : frozen.itemId();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeConnectionDto> connections(@NotNull Set<AvoidedConnection> avoided) {
    return avoided.isEmpty()
        ? List.of()
        : catalogues.current().connections().stream()
            .map(TradeRouteCatalogue.Connection::ends)
            .filter(ends -> avoided.stream().anyMatch(asked -> isMeant(asked, ends)))
            .map(ends ->
                Stream.of(ends.first().starSystemId(), ends.second().starSystemId())
                    .sorted()
                    .map(ExchangeTradeRefDto::of)
                    .toList())
            .distinct()
            .map(ExchangeTradeConnectionDto::new)
            .toList();
  }

  private static boolean isMeant(@NotNull AvoidedConnection asked, @NotNull JumpConnection ends) {
    return asked.isBetween(ends.first().orbitId(), ends.second().orbitId());
  }

  @Nullable
  private static ExchangeTradeRefDto reference(@Nullable UUID id) {
    return id == null ? null : ExchangeTradeRefDto.of(id);
  }

  @NotNull
  @Unmodifiable
  private static List<ExchangeTradeRefDto> references(@NotNull Collection<UUID> ids) {
    return ids.stream().sorted().map(ExchangeTradeRefDto::of).toList();
  }
}
