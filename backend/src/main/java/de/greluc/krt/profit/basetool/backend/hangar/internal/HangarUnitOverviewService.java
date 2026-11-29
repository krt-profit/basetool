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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCount;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads of the unit overview (REQ-HANGAR-001, -003): the paged type rows and the box „Nicht
 * flugbereit" of the held concept ships, both in the caller's unit-overview scope and under one
 * search. Counts and owner rows use the same {@link ScopePredicate}, so no ship outside the scope
 * is surfaced; the owner rows cover only the ships of units in which the caller holds officer
 * reach, and whether the caller sees them at all is decided by the controller.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarUnitOverviewService {

  private final ShipRepository shipRepository;
  private final ShipTypeMapper shipTypeMapper;
  private final RequestScopeResolver requestScopeResolver;
  private final AccessGateService accessGateService;
  private final HangarRelocationGuard relocationGuard;

  /**
   * Returns one page of the type rows: per ship type that is no concept ship, its ship count and
   * fitted count, optionally with the owner rows.
   *
   * @param pageable page request (sortable by {@code shipType.name})
   * @param includeOwnerDetails whether to load the owner rows
   * @param query optional ship-type/manufacturer name filter; {@code null} or blank means no filter
   * @return one page of per-ship-type aggregates
   */
  @NotNull
  public Page<SquadronShipOverviewDto> getSquadronOverview(
      @NotNull Pageable pageable, boolean includeOwnerDetails, @Nullable String query) {
    ScopePredicate scope = requestScopeResolver.currentUnitOverviewScope();
    Page<Object[]> rows =
        shipRepository.countShipsByType(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            normalized(query),
            pageable);
    Map<UUID, List<SquadronShipDetailDto>> owners =
        includeOwnerDetails
            ? ownerRows(scope, rows.getContent().stream().map(row -> (ShipType) row[0]).toList())
            : null;
    return rows.map(row -> {
      ShipType type = (ShipType) row[0];
      return new SquadronShipOverviewDto(
          shipTypeMapper.toDto(type),
          ((Number) row[1]).longValue(),
          row[2] != null ? ((Number) row[2]).longValue() : 0L,
          ownersOf(owners, type));
    });
  }

  /**
   * Returns the box „Nicht flugbereit": per concept ship type with ships in scope, its ship count,
   * optionally with the owner rows. The box is not paged; the number of concept types bounds it.
   *
   * @param includeOwnerDetails whether to load the owner rows
   * @param query optional ship-type/manufacturer name filter; {@code null} or blank means no filter
   * @return the rows in ship-type name order
   */
  @NotNull
  public List<SquadronConceptShipDto> getConceptShips(
      boolean includeOwnerDetails, @Nullable String query) {
    ScopePredicate scope = requestScopeResolver.currentUnitOverviewScope();
    List<ShipTypeCount> rows =
        shipRepository.countConceptShipsByType(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            normalized(query));
    Map<UUID, List<SquadronShipDetailDto>> owners =
        includeOwnerDetails
            ? ownerRows(scope, rows.stream().map(ShipTypeCount::shipType).toList())
            : null;
    return rows.stream()
        .map(row ->
            new SquadronConceptShipDto(
                shipTypeMapper.toDto(row.shipType()),
                row.count(),
                ownersOf(owners, row.shipType())))
        .toList();
  }

  /**
   * Loads the owner rows of the given types' ships in scope, keeping the ships of units in which
   * the caller holds officer reach.
   *
   * @param scope the caller's unit-overview scope
   * @param types the listed ship types
   * @return the owner rows per ship type id; a type without a reached ship has no entry
   */
  @NotNull
  private Map<UUID, List<SquadronShipDetailDto>> ownerRows(
      @NotNull ScopePredicate scope, @NotNull List<ShipType> types) {
    if (types.isEmpty()) {
      return Map.of();
    }
    List<Ship> ships =
        shipRepository
            .findByShipTypeInScoped(
                types, scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds())
            .stream()
            .filter(ship -> accessGateService.canActAsOfficerInOwner(owningUnitId(ship)))
            .toList();
    Set<UUID> relocationPending = relocationGuard.pendingShips(ships);
    return ships.stream()
        .collect(
            Collectors.groupingBy(
                ship -> ship.getShipType().getId(),
                Collectors.mapping(
                    ship ->
                        new SquadronShipDetailDto(
                            ship.getOwner().getEffectiveName(),
                            ship.getLocation() != null ? ship.getLocation().getName() : null,
                            ship.isFitted(),
                            relocationPending.contains(ship.getId())),
                    Collectors.toList())));
  }

  /**
   * Picks one type's owner rows.
   *
   * @param owners the owner rows per ship type id, or {@code null} without owner details
   * @param type the ship type
   * @return the type's rows, empty when none is reached, or {@code null} without owner details
   */
  @Nullable
  private static List<SquadronShipDetailDto> ownersOf(
      @Nullable Map<UUID, List<SquadronShipDetailDto>> owners, @NotNull ShipType type) {
    return owners == null ? null : owners.getOrDefault(type.getId(), List.of());
  }

  /**
   * Trims the search term and escapes its LIKE wildcards.
   *
   * @param query the raw term, or {@code null}
   * @return the escaped term, or {@code null} for a blank one
   */
  @Nullable
  private static String normalized(@Nullable String query) {
    return LikePatterns.escapeNullable(StringNormalization.trimToNull(query));
  }

  /**
   * Returns the id of the org unit a ship belongs to.
   *
   * @param ship the ship
   * @return the unit's id, or {@code null} for a ship without a unit
   */
  @Nullable
  private static UUID owningUnitId(@NotNull Ship ship) {
    return ship.getOwningOrgUnit() == null ? null : ship.getOwningOrgUnit().getId();
  }
}
