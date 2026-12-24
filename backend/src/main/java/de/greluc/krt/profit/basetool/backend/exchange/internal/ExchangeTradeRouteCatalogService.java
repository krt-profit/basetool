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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeDrive;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeCategoryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeCommodityDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeJumpConnectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeJumpEndDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeQuantumDriveDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeShipTypeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeSystemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto.ExchangeTradeTerminalDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Answers the catalogue of the trade routes (REQ-TXCH-007). It keeps the document of the last data
 * version, so one version is always the same document.
 */
@Service
@RequiredArgsConstructor
public class ExchangeTradeRouteCatalogService {

  private final TradeRouteCatalogueReader catalogues;
  private final CatalogueTradeReferenceReader references;
  private final TradeRoutePlaces places;
  private final AtomicReference<ExchangeTradeRouteCatalogDto> latest = new AtomicReference<>();

  /**
   * Reads the catalogue of the current data version.
   *
   * @return the catalogue, each list sorted by name
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeTradeRouteCatalogDto catalog() {
    TradeRouteCatalogue catalogue = catalogues.current();
    ExchangeTradeRouteCatalogDto kept = latest.get();
    if (kept != null && kept.dataVersion().equals(catalogue.dataVersion())) {
      return kept;
    }
    ExchangeTradeRouteCatalogDto built =
        new ExchangeTradeRouteCatalogDto(
            catalogue.dataVersion(),
            starSystems(catalogue.starSystemIds()),
            jumpConnections(catalogue.connections()),
            terminals(catalogue.terminals()),
            categories(catalogue.categoryIds()),
            commodities(catalogue.commodities()),
            shipTypes(catalogue.shipTypes()),
            quantumDrives(catalogue.quantumDriveIds()));
    latest.set(built);
    return built;
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeSystemDto> starSystems(@NotNull Set<UUID> ids) {
    return references.names(CatalogueTradeKind.STAR_SYSTEM, ids).entrySet().stream()
        .map(row ->
            new ExchangeTradeSystemDto(
                row.getKey(), row.getValue().uexId(), ExchangeNames.cut(row.getValue().name())))
        .sorted(byName(ExchangeTradeSystemDto::name, ExchangeTradeSystemDto::bt))
        .toList();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeJumpConnectionDto> jumpConnections(
      @NotNull List<TradeRouteCatalogue.Connection> connections) {
    Map<UUID, CatalogueTradeGateway> gateways =
        references.gateways(
            connections.stream()
                .flatMap(connection -> ends(connection).map(JumpGateway::orbitId))
                .collect(Collectors.toUnmodifiableSet()));
    Map<UUID, TradeRoutePlaces.Site> sites = new HashMap<>();
    gateways.forEach((orbitId, gateway) ->
        sites.put(orbitId, new TradeRoutePlaces.Site(gateway.place(), gateway.starmapObjectId())));
    Map<UUID, ExchangeTradePlaceDto> named = places.of(sites);
    return connections.stream()
        .filter(connection -> ends(connection).allMatch(end -> named.containsKey(end.orbitId())))
        .sorted(
            Comparator.comparing(
                    (TradeRouteCatalogue.Connection row) -> row.ends().first().starSystemName())
                .thenComparing(row -> row.ends().second().starSystemName())
                .thenComparing(row -> row.ends().first().orbitId()))
        .map(connection ->
            new ExchangeTradeJumpConnectionDto(
                ends(connection)
                    .map(end ->
                        new ExchangeTradeJumpEndDto(
                            end.starSystemId(), Objects.requireNonNull(named.get(end.orbitId()))))
                    .toList(),
                connection.largestShipSize()))
        .toList();
  }

  @NotNull
  private static Stream<JumpGateway> ends(@NotNull TradeRouteCatalogue.Connection connection) {
    return Stream.of(connection.ends().first(), connection.ends().second());
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeTerminalDto> terminals(
      @NotNull List<TradeRouteCatalogue.Terminal> terminals) {
    Map<UUID, UUID> starmapObjects = new HashMap<>();
    terminals.forEach(terminal -> starmapObjects.put(terminal.id(), terminal.placeId()));
    Map<UUID, CatalogueTradeTerminal> known = references.terminals(starmapObjects.keySet());
    Map<UUID, ExchangeTradePlaceDto> named = places.ofTerminals(starmapObjects, known);
    return terminals.stream()
        .filter(terminal -> known.containsKey(terminal.id()) && named.containsKey(terminal.id()))
        .map(terminal -> {
          CatalogueTradeTerminal row = Objects.requireNonNull(known.get(terminal.id()));
          return new ExchangeTradeTerminalDto(
              terminal.id(),
              row.uexId(),
              ExchangeNames.cut(row.name()),
              Objects.requireNonNull(named.get(terminal.id())),
              terminal.starSystemId(),
              terminal.locationKind(),
              terminal.loadingModes().stream().sorted().toList(),
              terminal.maxContainerScu(),
              terminal.refuelling(),
              terminal.armistice(),
              terminal.monitored());
        })
        .sorted(byName(ExchangeTradeTerminalDto::name, ExchangeTradeTerminalDto::bt))
        .toList();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeCategoryDto> categories(@NotNull Set<UUID> ids) {
    return references.names(CatalogueTradeKind.CATEGORY, ids).entrySet().stream()
        .map(row ->
            new ExchangeTradeCategoryDto(
                row.getKey(),
                ExchangeNames.cut(row.getValue().name()),
                row.getValue().categoryId()))
        .sorted(byName(ExchangeTradeCategoryDto::name, ExchangeTradeCategoryDto::bt))
        .toList();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeCommodityDto> commodities(
      @NotNull List<TradeRouteCatalogue.Commodity> commodities) {
    Map<UUID, CatalogueTradeName> known =
        references.names(
            CatalogueTradeKind.COMMODITY,
            commodities.stream()
                .map(TradeRouteCatalogue.Commodity::id)
                .collect(Collectors.toUnmodifiableSet()));
    return commodities.stream()
        .filter(commodity -> known.containsKey(commodity.id()))
        .map(commodity -> {
          CatalogueTradeName row = Objects.requireNonNull(known.get(commodity.id()));
          return new ExchangeTradeCommodityDto(
              commodity.id(),
              row.uexId(),
              ExchangeNames.cut(row.name()),
              row.categoryId(),
              commodity.illegal(),
              commodity.warnings().stream().sorted().toList());
        })
        .sorted(byName(ExchangeTradeCommodityDto::name, ExchangeTradeCommodityDto::bt))
        .toList();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeShipTypeDto> shipTypes(
      @NotNull List<TradeRouteCatalogue.OfferedShipType> shipTypes) {
    Map<UUID, CatalogueTradeName> known =
        references.names(
            CatalogueTradeKind.SHIP_TYPE,
            shipTypes.stream()
                .map(TradeRouteCatalogue.OfferedShipType::id)
                .collect(Collectors.toUnmodifiableSet()));
    return shipTypes.stream()
        .filter(type -> known.containsKey(type.id()))
        .map(type -> {
          CatalogueTradeName row = Objects.requireNonNull(known.get(type.id()));
          return new ExchangeTradeShipTypeDto(
              type.id(),
              row.uexId(),
              ExchangeNames.cut(row.name()),
              type.scu(),
              type.defaultDriveId());
        })
        .sorted(byName(ExchangeTradeShipTypeDto::name, ExchangeTradeShipTypeDto::bt))
        .toList();
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeQuantumDriveDto> quantumDrives(@NotNull Set<UUID> ids) {
    return references.drives(ids).entrySet().stream()
        .map(row -> drive(row.getKey(), row.getValue()))
        .sorted(byName(ExchangeTradeQuantumDriveDto::name, ExchangeTradeQuantumDriveDto::bt))
        .toList();
  }

  @NotNull
  private static ExchangeTradeQuantumDriveDto drive(
      @NotNull UUID id, @NotNull CatalogueTradeDrive drive) {
    return new ExchangeTradeQuantumDriveDto(
        id,
        drive.uexId(),
        ExchangeNames.cut(drive.name()),
        drive.size(),
        drive.itemClass(),
        drive.grade());
  }

  @NotNull
  private static <T> Comparator<T> byName(
      @NotNull Function<T, String> name, @NotNull Function<T, UUID> id) {
    return Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER).thenComparing(id);
  }
}
