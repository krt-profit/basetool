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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeDrive;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UexKeyRef;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.DriveRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.GatewayRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.GuidRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.NameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.PlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeReferenceRepository.TerminalRow;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the external references of trade catalogue rows from the synced tables. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class CatalogueTradeReferenceReaderService implements CatalogueTradeReferenceReader {

  private final TradeReferenceRepository references;

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, CatalogueTradeTerminal> terminals(@NotNull Set<UUID> ids) {
    return byId(
        ids,
        references::findTerminals,
        TerminalRow::getId,
        row -> new CatalogueTradeTerminal(row.getUexId(), row.getName(), place(row)));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, CatalogueTradePlace> placesAt(@NotNull Set<UUID> starmapObjectIds) {
    return byId(
        starmapObjectIds,
        references::findPlacesAt,
        PlaceRow::getId,
        CatalogueTradeReferenceReaderService::place);
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, CatalogueTradeGateway> gateways(@NotNull Set<UUID> orbitIds) {
    return byId(
        orbitIds,
        references::findGateways,
        GatewayRow::getId,
        row -> new CatalogueTradeGateway(place(row), row.getStarmapObjectId()));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, UUID> starmapGuids(@NotNull Set<UUID> starmapObjectIds) {
    return byId(starmapObjectIds, references::findGuids, GuidRow::getId, GuidRow::getGuid);
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, CatalogueTradeName> names(
      @NotNull CatalogueTradeKind kind, @NotNull Set<UUID> ids) {
    return switch (kind) {
      case TERMINAL ->
          byId(
              ids,
              references::findTerminals,
              TerminalRow::getId,
              row -> new CatalogueTradeName(row.getUexId(), row.getName(), null));
      case QUANTUM_DRIVE ->
          byId(
              ids,
              references::findDrives,
              DriveRow::getId,
              row -> new CatalogueTradeName(row.getUexId(), row.getName(), null));
      case STAR_SYSTEM -> named(ids, references::findStarSystems);
      case COMMODITY -> named(ids, references::findCommodities);
      case CATEGORY -> named(ids, references::findCategories);
      case SHIP_TYPE -> named(ids, references::findShipTypes);
    };
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, CatalogueTradeDrive> drives(@NotNull Set<UUID> ids) {
    return byId(
        ids,
        references::findDrives,
        DriveRow::getId,
        row ->
            new CatalogueTradeDrive(
                row.getUexId(),
                row.getName(),
                row.getSize(),
                row.getItemClass() == null ? null : ShipComponentClass.valueOf(row.getItemClass()),
                row.getGrade()));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<Integer, UUID> idsByUexId(
      @NotNull CatalogueTradeKind kind, @NotNull Set<Integer> uexIds) {
    if (uexIds.isEmpty()) {
      return Map.of();
    }
    List<UexKeyRef> rows =
        switch (kind) {
          case TERMINAL -> references.findTerminalIds(uexIds);
          case STAR_SYSTEM -> references.findStarSystemIds(uexIds);
          case COMMODITY -> references.findCommodityIds(uexIds);
          case CATEGORY -> List.of();
          case SHIP_TYPE -> references.findShipTypeIds(uexIds);
          case QUANTUM_DRIVE -> references.findItemIds(uexIds);
        };
    return rows.stream()
        .collect(Collectors.toUnmodifiableMap(UexKeyRef::getUexId, UexKeyRef::getId));
  }

  @NotNull
  private static Map<UUID, CatalogueTradeName> named(
      @NotNull Set<UUID> ids, @NotNull Function<Collection<UUID>, List<NameRow>> find) {
    return byId(
        ids,
        find,
        NameRow::getId,
        row -> new CatalogueTradeName(row.getUexId(), row.getName(), row.getCategoryId()));
  }

  /** Reads rows and keeps the first of each id. */
  @NotNull
  private static <R, V> Map<UUID, V> byId(
      @NotNull Set<UUID> ids,
      @NotNull Function<Collection<UUID>, List<R>> find,
      @NotNull Function<R, UUID> id,
      @NotNull Function<R, V> value) {
    return ids.isEmpty()
        ? Map.of()
        : find.apply(ids).stream()
            .collect(Collectors.toUnmodifiableMap(id, value, (first, _) -> first));
  }

  @NotNull
  private static CatalogueTradePlace place(@NotNull PlaceRow row) {
    return new CatalogueTradePlace(
        row.getPlaceName(), row.getUexCityId(), row.getUexSpaceStationId());
  }
}
