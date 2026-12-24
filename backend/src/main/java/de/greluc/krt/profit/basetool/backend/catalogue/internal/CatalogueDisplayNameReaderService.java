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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the English display names, ship roles and careers the member variant of the catalogue
 * exchange carries (ADR-0468); the one class that reads game texts for the exchange, and only those
 * English texts, never a description or a German text (ArchitectureTest).
 */
@Service
@RequiredArgsConstructor
class CatalogueDisplayNameReaderService implements CatalogueDisplayNameReader {

  private final CatalogueContractFactsRepository contracts;
  private final CatalogueFactionFactsRepository factions;
  private final CatalogueShipFactsRepository ships;
  private final StarmapObjectRepository starmapObjects;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, ContractTexts> contractTexts() {
    Map<UUID, ContractTexts> texts = new HashMap<>();
    for (GameContract contract : contracts.findAllContracts()) {
      texts.put(
          contract.getP4kUuid(),
          new ContractTexts(
              contract.getTitle(),
              contract.getContractor(),
              contract.getMissionType(),
              contract.getOfferPlaces().stream().map(GameContractPlace::name).toList(),
              contract.getPickupPlaces().stream().map(GameContractPlace::name).toList()));
    }
    return Map.copyOf(texts);
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public ReputationNames reputationNames() {
    Map<UUID, List<String>> perks = new HashMap<>();
    for (ReputationPerkList list : factions.findAllPerkLists()) {
      perks.put(list.getP4kUuid(), list.getPerks().stream().map(ReputationPerk::name).toList());
    }
    return new ReputationNames(
        names(factions.findAllFactions(), FactionReputation::getName),
        names(factions.findAllScopes(), ReputationScope::getName),
        names(factions.findAllStandings(), ReputationStanding::getName),
        Map.copyOf(perks),
        names(factions.findAllGameFactions(), GameFaction::getName));
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, ShipTexts> shipTexts() {
    Map<UUID, ShipTexts> texts = new HashMap<>();
    for (ShipType ship : ships.findAllShipTypes()) {
      String role = ship.getRole();
      String career = ship.getCareer();
      if (role != null || career != null) {
        texts.put(ship.getId(), new ShipTexts(role, career));
      }
    }
    return Map.copyOf(texts);
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, String> starmapNames() {
    return namesOf(starmapObjects.findAll());
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, String> starmapNames(@NotNull Set<UUID> guids) {
    return guids.isEmpty() ? Map.of() : namesOf(starmapObjects.findByP4kUuidIn(guids));
  }

  @NotNull
  @Unmodifiable
  private static Map<UUID, String> namesOf(@NotNull List<StarmapObject> objects) {
    Map<UUID, String> names = new HashMap<>();
    for (StarmapObject object : objects) {
      String name = object.getName();
      if (name != null) {
        names.put(object.getP4kUuid(), name);
      }
    }
    return Map.copyOf(names);
  }

  /**
   * Collects the names of rows by their P4K GUID, leaving out a row without a name.
   *
   * @param rows the rows
   * @param name reads a row's English name
   * @param <T> the row type
   * @return the names by GUID
   */
  @NotNull
  @Unmodifiable
  private static <T extends P4kKeyedRow> Map<UUID, String> names(
      @NotNull List<T> rows, @NotNull Function<T, String> name) {
    Map<UUID, String> names = new HashMap<>();
    for (T row : rows) {
      String value = name.apply(row);
      if (value != null) {
        names.put(row.getP4kUuid(), value);
      }
    }
    return Map.copyOf(names);
  }
}
