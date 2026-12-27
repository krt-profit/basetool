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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCounts;
import de.greluc.krt.profit.basetool.backend.hangar.api.UnitOverviewShips;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * reach, and whether the caller sees them at all is decided by the controller. A loaner counts as a
 * ship of its type in its own unit; its owner row marks it a loaner and never names the type that
 * grants it.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarUnitOverviewService implements UnitOverviewShips {

  /** The order of a concept type's loaners in the box. */
  private static final Comparator<ShipType> BY_NAME =
      Comparator.comparing(ShipType::getName, String.CASE_INSENSITIVE_ORDER);

  private final ShipRepository shipRepository;
  private final UnitOverviewShipRepository overviewShips;
  private final ShipTypeRepository shipTypeRepository;
  private final ShipTypeMapper shipTypeMapper;
  private final LoanerGrants loanerGrants;
  private final RequestScopeResolver requestScopeResolver;
  private final AccessGateService accessGateService;
  private final HangarRelocationGuard relocationGuard;

  /**
   * Returns one page of the type rows: per ship type that is no concept ship, its ship count with
   * its loaners, its fitted count and how many of the ships are loaners, optionally with the owner
   * rows.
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
    Page<ShipTypeCounts> rows =
        shipRepository.countShipsByType(
            scope.adminAllScope(),
            scope.activeOrgUnitId(),
            scope.memberOrgUnitIds(),
            normalized(query),
            pageable);
    Map<UUID, List<SquadronShipDetailDto>> owners =
        includeOwnerDetails
            ? ownerRows(scope, rows.getContent().stream().map(ShipTypeCounts::shipType).toList())
            : null;
    return rows.map(row ->
        new SquadronShipOverviewDto(
            shipTypeMapper.toDto(row.shipType()),
            row.total(),
            row.fitted(),
            row.loaners(),
            ownersOf(owners, row.shipType())));
  }

  /**
   * Returns the box „Nicht flugbereit": per concept ship type with ships in scope, its ship count
   * and the loaners it grants under the applied loaner matrix, optionally with the owner rows. The
   * box is not paged; the number of concept types bounds it.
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
    List<ShipType> types = rows.stream().map(ShipTypeCount::shipType).toList();
    Map<UUID, List<ShipTypeDto>> grants = grantsOf(types);
    Map<UUID, List<SquadronShipDetailDto>> owners =
        includeOwnerDetails ? ownerRows(scope, types) : null;
    return rows.stream()
        .map(row ->
            new SquadronConceptShipDto(
                shipTypeMapper.toDto(row.shipType()),
                row.count(),
                grants.getOrDefault(row.shipType().getId(), List.of()),
                ownersOf(owners, row.shipType())))
        .toList();
  }

  @Override
  public @NotNull List<Ship> ofType(@NotNull UUID shipTypeId) {
    return reached(
        requestScopeResolver.currentUnitOverviewScope(),
        List.of(shipTypeRepository.getReferenceById(shipTypeId)));
  }

  @Override
  public @NotNull Optional<Ship> find(@NotNull UUID shipId) {
    ScopePredicate scope = requestScopeResolver.currentUnitOverviewScope();
    return overviewShips
        .findScoped(
            shipId, scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds())
        .filter(this::reaches);
  }

  /**
   * Reads the loaners the given concept types grant under the applied loaner matrix, from the
   * catalogue alone: what the members hold plays no part.
   *
   * @param conceptTypes the concept types of the box
   * @return each granting type's loaner types in name order; a type granting none has no entry
   */
  @NotNull
  private Map<UUID, List<ShipTypeDto>> grantsOf(@NotNull List<ShipType> conceptTypes) {
    if (conceptTypes.isEmpty()) {
      return new HashMap<>();
    }
    Set<LoanerPair> pairs =
        loanerGrants.grantedBy(conceptTypes.stream().map(ShipType::getId).toList());
    if (pairs.isEmpty()) {
      return new HashMap<>();
    }
    Map<UUID, List<UUID>> grantersByLoaner =
        pairs.stream()
            .collect(
                Collectors.groupingBy(
                    LoanerPair::loanerTypeId,
                    Collectors.mapping(LoanerPair::shipTypeId, Collectors.toList())));
    Map<UUID, List<ShipTypeDto>> grants = new HashMap<>();
    shipTypeRepository.findAllById(grantersByLoaner.keySet()).stream()
        .sorted(BY_NAME)
        .forEach(loaner -> {
          ShipTypeDto dto = shipTypeMapper.toDto(loaner);
          grantersByLoaner
              .getOrDefault(loaner.getId(), List.of())
              .forEach(granter -> grants.computeIfAbsent(granter, _ -> new ArrayList<>()).add(dto));
        });
    return grants;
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
    List<Ship> ships = reached(scope, types);
    Set<UUID> relocationPending = relocationGuard.pendingShips(ships);
    return ships.stream()
        .collect(
            Collectors.groupingBy(
                ship -> ship.getShipType().getId(),
                Collectors.mapping(
                    ship ->
                        new SquadronShipDetailDto(
                            ship.getId(),
                            ship.getOwner().getEffectiveName(),
                            ship.getLocation() != null ? ship.getLocation().getId() : null,
                            ship.getLocation() != null ? ship.getLocation().getName() : null,
                            ship.isFitted(),
                            relocationPending.contains(ship.getId()),
                            ship.isLoaner()),
                    Collectors.toList())));
  }

  private @NotNull List<Ship> reached(
      @NotNull ScopePredicate scope, @NotNull List<ShipType> types) {
    return shipRepository
        .findByShipTypeInScoped(
            types, scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds())
        .stream()
        .filter(this::reaches)
        .toList();
  }

  private boolean reaches(@NotNull Ship ship) {
    return accessGateService.canActAsOfficerInOwner(owningUnitId(ship));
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
   * @param ship the ship of an owner row
   * @return the unit's id, or {@code null} for a ship without a unit
   */
  @Nullable
  private static UUID owningUnitId(@NotNull Ship ship) {
    return ship.getOwningOrgUnit() == null ? null : ship.getOwningOrgUnit().getId();
  }
}
