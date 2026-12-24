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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GatewayFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the catalogue of a data version once and keeps the last one. */
@Service
@RequiredArgsConstructor
class StoredTradeRouteCatalogue implements TradeRouteCatalogueReader {

  private final RouteDataSource source;
  private final TravelCatalogueReader travel;
  private final ShipTypeRepository shipTypes;
  private final QuantumDriveCatalogue quantumDrives;
  private final AtomicReference<TradeRouteCatalogue> latest = new AtomicReference<>();

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public TradeRouteCatalogue current() {
    RouteData data = source.current();
    TradeRouteCatalogue kept = latest.get();
    if (kept != null && kept.dataVersion().equals(data.version())) {
      return kept;
    }
    TradeRouteCatalogue built = build(data);
    latest.set(built);
    return built;
  }

  @NotNull
  private TradeRouteCatalogue build(@NotNull RouteData data) {
    RouteCatalogue catalogue = data.catalogue();
    return new TradeRouteCatalogue(
        data.version(),
        catalogue.starSystemIds(),
        connections(data.geometry().systemGraph().connections()),
        catalogue.terminals().values().stream().map(StoredTradeRouteCatalogue::terminal).toList(),
        catalogue.categoryIds(),
        catalogue.commodities().values().stream()
            .map(StoredTradeRouteCatalogue::commodity)
            .toList(),
        offeredShipTypes(),
        quantumDrives.drives().stream()
            .filter(QuantumDriveFacts::selectable)
            .map(QuantumDriveFacts::gameItemId)
            .collect(Collectors.toUnmodifiableSet()));
  }

  @NotNull
  @Unmodifiable
  private List<TradeRouteCatalogue.Connection> connections(
      @NotNull List<JumpConnection> connections) {
    Map<UUID, JumpTunnelSize> sizes = largestShipSizes(travel.read());
    return connections.stream()
        .map(connection ->
            new TradeRouteCatalogue.Connection(
                connection,
                Stream.of(connection.first(), connection.second())
                    .map(end -> sizes.get(end.orbitId()))
                    .filter(Objects::nonNull)
                    .min(JumpTunnelSize::compareTo)
                    .orElse(null)))
        .toList();
  }

  /** Reads the largest ship size at each gateway orbit whose jump point states one. */
  @NotNull
  private static Map<UUID, JumpTunnelSize> largestShipSizes(@NotNull TravelCatalogueFacts facts) {
    Map<UUID, JumpTunnelSize> byJumpPoint = new HashMap<>();
    for (TravelObjectFacts object : facts.objects()) {
      JumpTunnelSize size = object.largestShipSize();
      if (size != null) {
        byJumpPoint.put(object.id(), size);
      }
    }
    Map<UUID, JumpTunnelSize> byOrbit = new HashMap<>();
    for (GatewayFacts gateway : facts.gateways()) {
      JumpTunnelSize size = byJumpPoint.get(gateway.jumpPointId());
      if (size != null) {
        byOrbit.put(gateway.orbitId(), size);
      }
    }
    return byOrbit;
  }

  @NotNull
  private static TradeRouteCatalogue.Terminal terminal(@NotNull RouteTerminal terminal) {
    return new TradeRouteCatalogue.Terminal(
        terminal.id(),
        terminal.starSystemId(),
        terminal.placeId(),
        terminal.locationKind(),
        terminal.loadingModes(),
        terminal.maxContainerScu(),
        terminal.refuelling(),
        terminal.armistice(),
        terminal.monitored());
  }

  @NotNull
  private static TradeRouteCatalogue.Commodity commodity(@NotNull RouteCommodity commodity) {
    return new TradeRouteCatalogue.Commodity(
        commodity.id(), commodity.illegal(), commodity.warnings());
  }

  @NotNull
  @Unmodifiable
  private List<TradeRouteCatalogue.OfferedShipType> offeredShipTypes() {
    List<ShipType> haulers =
        shipTypes.findAll().stream()
            .filter(OfferedShipTypes::isOffered)
            .filter(type -> type.getVehicleKind() == ShipVehicleKind.SPACESHIP)
            .filter(type -> ShipHold.ofType(type).scu() > 0)
            .toList();
    Map<UUID, QuantumDrivePort> ports =
        quantumDrives.portsOf(haulers.stream().map(ShipType::getId).toList());
    return haulers.stream()
        .filter(type -> takesQuantumDrive(type, ports.get(type.getId())))
        .map(type -> offered(type, ports.get(type.getId())))
        .toList();
  }

  private static boolean takesQuantumDrive(
      @NotNull ShipType type, @Nullable QuantumDrivePort port) {
    return port == null
        ? Boolean.TRUE.equals(type.getIsQuantumCapable())
        : !QuantumDrivePort.NONE.equals(port);
  }

  @NotNull
  private static TradeRouteCatalogue.OfferedShipType offered(
      @NotNull ShipType type, @Nullable QuantumDrivePort port) {
    return new TradeRouteCatalogue.OfferedShipType(
        type.getId(), ShipHold.ofType(type).scu(), port == null ? null : port.factoryDriveId());
  }
}
