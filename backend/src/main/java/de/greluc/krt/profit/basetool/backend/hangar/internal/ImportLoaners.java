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

import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipMapper;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetExportParser.FleetExport;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetExportParser.FleetImportEntry;
import de.greluc.krt.profit.basetool.backend.hangar.internal.PossibleLoanerEntries.SetAside;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The loaner side of a hangar import (REQ-HANGAR-015): it sets aside the possible loaners of an
 * upload whose format lists loaners as ships, under CCU Game's reading of the applied matrix
 * restricted to the upload's own ship types ({@link PossibleLoanerTypes}), and reports what the
 * result dialog shows of loaners: the possible loaners, the possible former loaners the upload
 * leaves unexplained and the loaners the import's reconcile added.
 */
@Component
@RequiredArgsConstructor
class ImportLoaners {

  /** Orders names for the result dialog. */
  private static final Comparator<String> BY_NAME = String.CASE_INSENSITIVE_ORDER;

  private final PossibleLoanerTypes possibleLoanerTypes;
  private final FormerLoaners formerLoaners;
  private final ShipTypeRepository shipTypeRepository;
  private final ShipMapper shipMapper;

  /**
   * Sets aside at most one entry of each possible loaner type the upload lists, unless the member
   * chose to import it as an own ship; an upload of another format keeps every entry.
   *
   * @param export the parsed upload
   * @param entriesByShipType the upload's resolved entries by ship type
   * @param importAsOwned the possible loaner types the member chose to import as own ships
   * @return the entries left to match and create, and the possible loaners
   */
  @NotNull
  SetAside setAside(
      @NotNull FleetExport export,
      @NotNull Map<UUID, List<FleetImportEntry>> entriesByShipType,
      @NotNull Collection<UUID> importAsOwned) {
    if (!export.listsLoanersAsShips() || entriesByShipType.isEmpty()) {
      return PossibleLoanerEntries.none(entriesByShipType);
    }
    return PossibleLoanerEntries.setAside(
        entriesByShipType,
        possibleLoanerTypes.possibleLoaners(entriesByShipType.keySet()),
        importAsOwned);
  }

  /**
   * Collects what the result dialog shows of loaners.
   *
   * @param member the importing member
   * @param setAside the upload after its possible loaners were set aside
   * @param fileTypes the upload's resolved ship types by id
   * @param loanersAdded the loaner types the import's reconcile added
   * @param unexplained the member's ships no entry of the upload matched
   * @return the possible loaners, the possible former loaners and the names of the added loaners
   */
  @NotNull
  Findings findings(
      @NotNull UUID member,
      @NotNull SetAside setAside,
      @NotNull Map<UUID, ShipType> fileTypes,
      @NotNull Set<UUID> loanersAdded,
      @NotNull Collection<Ship> unexplained) {
    Set<UUID> candidateTypes = new HashSet<>(setAside.possibleLoaners().keySet());
    candidateTypes.addAll(loanersAdded);
    List<ShipDto> former =
        formerLoaners.amongUnexplained(member, candidateTypes, unexplained).stream()
            .sorted(
                Comparator.comparing((Ship ship) -> ship.getShipType().getName(), BY_NAME)
                    .thenComparing(Ship::getName, Comparator.nullsFirst(BY_NAME)))
            .map(shipMapper::toOwnerDto)
            .toList();
    return new Findings(
        possibleLoaners(setAside, fileTypes),
        former,
        names(loanersAdded),
        setAside.importedAsOwned().size());
  }

  /**
   * Lists the possible loaners with the upload's ship types that name them.
   *
   * @param setAside the upload after its possible loaners were set aside
   * @param fileTypes the upload's resolved ship types by id, which hold both sides of each pair
   * @return one entry per possible loaner type, in name order
   */
  @NotNull
  private static List<PossibleLoanerDto> possibleLoaners(
      @NotNull SetAside setAside, @NotNull Map<UUID, ShipType> fileTypes) {
    return setAside.possibleLoaners().entrySet().stream()
        .map(entry ->
            new PossibleLoanerDto(
                entry.getKey(),
                nameOf(fileTypes, entry.getKey()),
                entry.getValue().stream()
                    .map(granting -> nameOf(fileTypes, granting))
                    .sorted(BY_NAME)
                    .toList()))
        .sorted(Comparator.comparing(PossibleLoanerDto::name, BY_NAME))
        .toList();
  }

  /**
   * Reads the name of one of the upload's ship types.
   *
   * @param fileTypes the upload's resolved ship types by id
   * @param shipTypeId the type
   * @return its name
   */
  @NotNull
  private static String nameOf(@NotNull Map<UUID, ShipType> fileTypes, @NotNull UUID shipTypeId) {
    return Objects.requireNonNull(fileTypes.get(shipTypeId)).getName();
  }

  /**
   * Reads the names of the given ship types in one query.
   *
   * @param shipTypeIds the types
   * @return their names, in name order
   */
  @NotNull
  @Unmodifiable
  private List<String> names(@NotNull Set<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return List.of();
    }
    return shipTypeRepository.findAllById(shipTypeIds).stream()
        .map(ShipType::getName)
        .sorted(BY_NAME)
        .toList();
  }

  /**
   * What the result dialog of one import shows of loaners.
   *
   * @param possibleLoaners the possible loaners set aside, in name order
   * @param formerLoaners the possible former loaners the upload leaves unexplained, by type and
   *     name
   * @param loanersAdded the names of the loaner types the import's reconcile added, in name order
   * @param importedAsOwned how many possible loaner types the member chose to import as own ships
   */
  record Findings(
      @NotNull @Unmodifiable List<PossibleLoanerDto> possibleLoaners,
      @NotNull @Unmodifiable List<ShipDto> formerLoaners,
      @NotNull @Unmodifiable List<String> loanersAdded,
      int importedAsOwned) {

    /**
     * Copies the lists so the findings stay immutable.
     *
     * @param possibleLoaners the possible loaners set aside
     * @param formerLoaners the possible former loaners
     * @param loanersAdded the names of the added loaner types
     * @param importedAsOwned how many possible loaner types were imported as own ships
     */
    Findings {
      possibleLoaners = List.copyOf(possibleLoaners);
      formerLoaners = List.copyOf(formerLoaners);
      loanersAdded = List.copyOf(loanersAdded);
    }
  }
}
