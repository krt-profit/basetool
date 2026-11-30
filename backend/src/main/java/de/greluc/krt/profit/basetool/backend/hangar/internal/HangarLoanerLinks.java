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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoanerLinksDto;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.HangarType;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.LoanerRow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relates the entries of a member's hangar to the member's loaners (REQ-HANGAR-042), per page from
 * three batch reads: the ship types of the member's hangar, the granting types each loaner row keeps
 * (REQ-HANGAR-036), the source the loaner feed and the export read too, and the member's hide marks
 * (REQ-HANGAR-044), so a hidden loaner is named on no granting ship. Also names the loaners each
 * concept ship type grants under the applied loaner matrix ({@link LoanerGrants}), for the ship
 * dialog's hint.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarLoanerLinks {

  private final LoanerRowRepository rows;
  private final LoanerHideMarkRepository hideMarks;
  private final LoanerGrants grants;
  private final ShipTypeRepository shipTypes;

  /**
   * Relates the listed entries of a member's hangar to the member's loaners: a loaner to the
   * distinct types of the member's ships it keeps as granting it, a granting ship to the loaners
   * that keep its type, the hidden ones left out.
   *
   * @param owner the hangar's owner
   * @param ships the listed entries, all of the owner
   * @return the relation per entry id; an entry that is neither a loaner with a granting ship nor a
   *     granting ship has none
   */
  public @NotNull @Unmodifiable Map<UUID, ShipLoanerLinksDto> of(
      @NotNull UUID owner, @NotNull Collection<Ship> ships) {
    if (ships.isEmpty()) {
      return Map.of();
    }
    Map<UUID, ShipType> ownTypes = new HashMap<>();
    Map<UUID, ShipType> loanerTypes = new HashMap<>();
    for (HangarType held : rows.findHangarTypes(owner)) {
      (held.loaner() ? loanerTypes : ownTypes).put(held.shipType().getId(), held.shipType());
    }
    Set<UUID> hidden = Set.copyOf(hideMarks.findHiddenShipTypeIds(owner));
    Map<UUID, List<ShipTypeNameDto>> grantsOf = new HashMap<>();
    Map<UUID, List<ShipTypeNameDto>> grantedBy = new HashMap<>();
    for (LoanerRow row : rows.findLoanerRows(List.of(owner))) {
      ShipType loaner = loanerTypes.get(row.shipTypeId());
      List<UUID> granting = row.grantingTypes();
      if (loaner == null || granting == null) {
        continue;
      }
      for (UUID grantingType : granting) {
        ShipType grantor = ownTypes.get(grantingType);
        if (grantor == null) {
          continue;
        }
        grantedBy
            .computeIfAbsent(loaner.getId(), _ -> new ArrayList<>())
            .add(ShipTypeNameDto.of(grantor));
        if (!hidden.contains(loaner.getId())) {
          grantsOf
              .computeIfAbsent(grantor.getId(), _ -> new ArrayList<>())
              .add(ShipTypeNameDto.of(loaner));
        }
      }
    }
    Map<UUID, ShipLoanerLinksDto> links = new HashMap<>();
    for (Ship ship : ships) {
      UUID typeId = ship.getShipType().getId();
      List<ShipTypeNameDto> by =
          ship.isLoaner() ? grantedBy.getOrDefault(typeId, List.of()) : List.of();
      List<ShipTypeNameDto> its =
          ship.isLoaner() ? List.of() : grantsOf.getOrDefault(typeId, List.of());
      if (!by.isEmpty() || !its.isEmpty()) {
        links.put(ship.getId(), new ShipLoanerLinksDto(byName(by), byName(its)));
      }
    }
    return Map.copyOf(links);
  }

  /**
   * Names the loaners every concept ship type grants under the applied loaner matrix revision.
   *
   * @return one entry per concept ship type that grants a loaner, ordered by the type's id
   */
  public @NotNull @Unmodifiable List<ShipTypeLoanersDto> conceptTypeGrants() {
    Set<LoanerPair> pairs = grants.grantedByConceptShips();
    if (pairs.isEmpty()) {
      return List.of();
    }
    Map<UUID, ShipType> loaners =
        shipTypes
            .findAllById(pairs.stream().map(LoanerPair::loanerTypeId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    Map<UUID, List<ShipTypeNameDto>> byGrantingType = new TreeMap<>();
    for (LoanerPair pair : pairs) {
      ShipType loaner = loaners.get(pair.loanerTypeId());
      if (loaner != null) {
        byGrantingType
            .computeIfAbsent(pair.shipTypeId(), _ -> new ArrayList<>())
            .add(ShipTypeNameDto.of(loaner));
      }
    }
    return byGrantingType.entrySet().stream()
        .map(entry -> new ShipTypeLoanersDto(entry.getKey(), byName(entry.getValue())))
        .toList();
  }

  /**
   * Orders type references by name.
   *
   * @param types the references
   * @return them in name order
   */
  private static @NotNull List<ShipTypeNameDto> byName(@NotNull List<ShipTypeNameDto> types) {
    return types.stream().sorted(ShipTypeNameDto.BY_NAME).toList();
  }
}
