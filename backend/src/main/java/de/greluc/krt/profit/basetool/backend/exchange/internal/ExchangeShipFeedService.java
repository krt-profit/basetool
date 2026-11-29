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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.ExchangeLocationGuid;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeInsuranceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLocationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgUnitDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTombstoneDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ExchangeShipRow;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's own ships as a snapshot and a change feed for exchange clients (REQ-XCH-013,
 * REQ-XCH-017, ADR-0224).
 *
 * <p>A snapshot pages through the member's ships by id and ends with the feed position it was taken
 * at; the feed answers each ship changed after the cursor once, with its current state or a
 * tombstone. Purchase data is never read; the coarse origin is sent as the ship reads it
 * (REQ-XCH-057), and the status of its type as the catalogue gives it (REQ-P4K-081). Every page
 * served counts as a hangar read of the client.
 */
@Service
@RequiredArgsConstructor
public class ExchangeShipFeedService {

  /** The insurance value of a lifetime insurance. */
  private static final String LTI = "LTI";

  /** The insurance kind of a number of months. */
  private static final String MONTHS = "MONTHS";

  private final ShipRepository shipRepository;
  private final ExchangeShipLinkRepository linkRepository;
  private final ExchangeFeedReader feedReader;
  private final LocationRepository locationRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final ExchangeHangarMetrics metrics;

  /**
   * Returns one page of the member's ships, each with the id the calling installation linked it to,
   * and counts it as a hangar read of the client.
   *
   * @param caller the client, installation and member
   * @param cursor the cursor the client echoed, or {@code null} for a new snapshot
   * @param limit the page size, clamped to {@code 1..}{@value ExchangeFeedReader#MAX_LIMIT}
   * @return the page
   * @throws ExchangeProblemException {@code 410 CURSOR_EXPIRED} for a cursor older than the
   *     retained changes or not issued by the server
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeShipPageDto page(
      @NotNull ExchangeCaller caller, @Nullable String cursor, int limit) {
    ExchangeShipPageDto page =
        feedReader.answer(
            cursor,
            limit,
            (at, afterId, size) -> snapshot(caller, at, afterId, size),
            (after, size) -> feed(caller, after, size));
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.SHIPS);
    return page;
  }

  /**
   * Reads one snapshot page.
   *
   * @param caller the caller
   * @param at the feed position the snapshot was taken at
   * @param afterId the last ship delivered
   * @param size the page size
   * @return the page
   */
  private @NotNull ExchangeShipPageDto snapshot(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeFeedPosition at,
      @NotNull UUID afterId,
      int size) {
    ExchangeFeedReader.Slice<ExchangeShipRow> page =
        ExchangeFeedReader.slice(
            shipRepository.findExchangeShips(caller.member(), afterId, PageRequest.of(0, size + 1)),
            size,
            at,
            ExchangeShipRow::id);
    Map<UUID, String> linked = links(caller, page.items());
    Map<UUID, UUID> guids = guids(page.items());
    Map<UUID, ShipTypeStatus> statuses = typeStatuses(page.items());
    return new ExchangeShipPageDto(
        page.items().stream()
            .map(ship -> toDto(ship, linked.get(ship.id()), guids, statuses))
            .toList(),
        List.of(),
        page.next(),
        page.more());
  }

  /**
   * Reads one feed page: each ship changed after the position, once, with its current state or a
   * tombstone.
   *
   * @param caller the caller
   * @param after the position
   * @param size the page size
   * @return the page
   */
  private @NotNull ExchangeShipPageDto feed(
      @NotNull ExchangeCaller caller, @NotNull ExchangeFeedPosition after, int size) {
    UUID member = caller.member();
    ExchangeFeedReader.Changes changes =
        feedReader.changes(member, ExchangeFeedResource.SHIP, after, size);
    Map<String, ExchangeShipRow> current =
        changes.keys().isEmpty()
            ? Map.of()
            : shipRepository
                .findExchangeShipsByIds(
                    member, changes.keys().stream().map(UUID::fromString).toList())
                .stream()
                .collect(Collectors.toMap(row -> row.id().toString(), Function.identity()));
    Map<UUID, String> linked = links(caller, current.values());
    Map<UUID, UUID> guids = guids(current.values());
    Map<UUID, ShipTypeStatus> statuses = typeStatuses(current.values());
    List<ExchangeShipDto> items = new ArrayList<>();
    List<ExchangeTombstoneDto> removed = new ArrayList<>();
    for (String key : changes.keys()) {
      ExchangeShipRow ship = current.get(key);
      if (ship != null) {
        items.add(toDto(ship, linked.get(ship.id()), guids, statuses));
      } else {
        removed.add(changes.tombstone(key, key));
      }
    }
    return new ExchangeShipPageDto(items, removed, changes.nextCursor(), changes.more());
  }

  /**
   * Reads the calling installation's ids of the given ships.
   *
   * @param caller the caller
   * @param ships the ships
   * @return the linked id by ship
   */
  private @NotNull Map<UUID, String> links(
      @NotNull ExchangeCaller caller, @NotNull Collection<ExchangeShipRow> ships) {
    if (ships.isEmpty()) {
      return Map.of();
    }
    return linkRepository
        .findByUserIdAndClientIdAndInstallationKeyAndShipIdIn(
            caller.member(),
            caller.clientId(),
            caller.installationKey(),
            ships.stream().map(ExchangeShipRow::id).toList())
        .stream()
        .collect(Collectors.toMap(ExchangeShipLink::getShipId, ExchangeShipLink::getExternalId));
  }

  /**
   * Reads the starmap GUIDs of the given ships' locations in one query.
   *
   * @param ships the ships
   * @return the GUID by location id; a location without one is absent
   */
  private @NotNull Map<UUID, UUID> guids(@NotNull Collection<ExchangeShipRow> ships) {
    Set<UUID> locations =
        ships.stream()
            .map(ExchangeShipRow::locationId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    if (locations.isEmpty()) {
      return Map.of();
    }
    return locationRepository.findExchangeGuids(locations).stream()
        .collect(
            Collectors.toMap(ExchangeLocationGuid::getLocationId, ExchangeLocationGuid::getGuid));
  }

  /**
   * Reads the status of the given ships' types in one query, through the catalogue's one function
   * for it (REQ-P4K-081).
   *
   * @param ships the ships
   * @return the status by ship type id
   */
  private @NotNull Map<UUID, ShipTypeStatus> typeStatuses(
      @NotNull Collection<ExchangeShipRow> ships) {
    Set<UUID> types = ships.stream().map(ExchangeShipRow::shipTypeId).collect(Collectors.toSet());
    if (types.isEmpty()) {
      return Map.of();
    }
    return shipTypeRepository.findAllById(types).stream()
        .collect(Collectors.toMap(ShipType::getId, ConceptShips::typeStatus));
  }

  /**
   * Maps a ship.
   *
   * @param ship the ship
   * @param externalId the calling installation's id for it, or {@code null}
   * @param guids the starmap GUID by location id
   * @param statuses the status by ship type id; a type merged away after the ship was read is
   *     missing, and the ship's move to the surviving type brings it into the feed again
   * @return the feed entry
   */
  private static @NotNull ExchangeShipDto toDto(
      @NotNull ExchangeShipRow ship,
      @Nullable String externalId,
      @NotNull Map<UUID, UUID> guids,
      @NotNull Map<UUID, ShipTypeStatus> statuses) {
    return new ExchangeShipDto(
        ship.id().toString(),
        externalId,
        ship.version() == null ? 0 : ship.version(),
        new ExchangeItemRefDto(
            ship.shipTypeId().toString(), ExchangeNames.cut(ship.shipTypeName())),
        ship.name() == null || ship.name().isBlank() ? null : ship.name(),
        insurance(ship.insurance()),
        ship.locationName() == null
            ? null
            : new ExchangeLocationDto(
                ExchangeNames.cut(ship.locationName()),
                ExchangeCatalogService.uex(ship.uexCityId(), ship.uexSpaceStationId()),
                ship.locationId() == null ? null : guids.get(ship.locationId())),
        ship.fitted(),
        orgUnit(ship.orgUnit()),
        ship.orgUnitVersion(),
        ship.effectiveOrigin().name(),
        statuses.get(ship.shipTypeId()));
  }

  /**
   * Maps a ship's org unit.
   *
   * @param unit the unit, or {@code null}
   * @return the unit with its id, name, shorthand and kind, or {@code null} when the ship has none
   */
  private static @Nullable ExchangeOrgUnitDto orgUnit(@Nullable OrgUnit unit) {
    return unit == null
        ? null
        : new ExchangeOrgUnitDto(unit.getId(), unit.getName(), unit.getShorthand(), unit.getKind());
  }

  /**
   * Reads the stored insurance.
   *
   * @param insurance {@code LTI}, the months as digits, or {@code null}
   * @return lifetime, or the months; a ship stored without insurance reads as zero months
   */
  static @NotNull ExchangeInsuranceDto insurance(@Nullable String insurance) {
    if (LTI.equals(insurance)) {
      return new ExchangeInsuranceDto(LTI, null);
    }
    if (insurance != null && insurance.matches("^\\d{1,3}$")) {
      return new ExchangeInsuranceDto(MONTHS, Math.min(Integer.parseInt(insurance), 120));
    }
    return new ExchangeInsuranceDto(MONTHS, 0);
  }
}
