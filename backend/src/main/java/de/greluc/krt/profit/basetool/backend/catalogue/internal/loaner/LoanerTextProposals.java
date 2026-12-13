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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ImportShipMatch;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMatcher;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentity;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Proposes the ship type of an open text (REQ-HANGAR-028): first through the RSI identities, whose
 * store name, with or without the manufacturer word, is the text (REQ-P4K-086); then through the
 * name matching of the hangar import (REQ-HANGAR-019). A ship text is matched against every ship
 * type, a loaner text only against the flight-ready game types; a text that finds no ship or
 * several proposes none.
 */
final class LoanerTextProposals {

  private final Map<String, Set<ShipType>> shipStoreNames;
  private final Map<String, Set<ShipType>> loanerStoreNames;
  private final ShipManufacturerWords words;
  private final ShipTypeMatcher.ShipTypeIndex shipIndex;
  private final ShipTypeMatcher.ShipTypeIndex loanerIndex;

  /**
   * Holds the indexes.
   *
   * @param shipStoreNames every ship type per store-name key of its RSI identities
   * @param loanerStoreNames the flight-ready game types per store-name key
   * @param words the manufacturer words the keys drop
   * @param shipIndex every ship type
   * @param loanerIndex the flight-ready game types
   */
  private LoanerTextProposals(
      @NotNull Map<String, Set<ShipType>> shipStoreNames,
      @NotNull Map<String, Set<ShipType>> loanerStoreNames,
      @NotNull ShipManufacturerWords words,
      @NotNull ShipTypeMatcher.ShipTypeIndex shipIndex,
      @NotNull ShipTypeMatcher.ShipTypeIndex loanerIndex) {
    this.shipStoreNames = shipStoreNames;
    this.loanerStoreNames = loanerStoreNames;
    this.words = words;
    this.shipIndex = shipIndex;
    this.loanerIndex = loanerIndex;
  }

  /**
   * Indexes a snapshot of the ship types and their RSI identities.
   *
   * @param shipTypes every ship type, manufacturers reachable
   * @param identities the RSI identities of the ship types
   * @return the proposals over that snapshot
   */
  static @NotNull LoanerTextProposals of(
      @NotNull List<ShipType> shipTypes, @NotNull Collection<ShipTypeRsiIdentity> identities) {
    ShipManufacturerWords words = ShipManufacturerWords.of(shipTypes);
    Map<UUID, ShipType> byId = new HashMap<>();
    shipTypes.forEach(shipType -> byId.put(shipType.getId(), shipType));
    return new LoanerTextProposals(
        storeNames(identities, byId, words, _ -> true),
        storeNames(identities, byId, words, LoanerTargets::qualifies),
        words,
        ShipTypeMatcher.buildIndex(shipTypes),
        ShipTypeMatcher.buildIndex(shipTypes.stream().filter(LoanerTargets::qualifies).toList()));
  }

  /**
   * Proposes the ship type a text maps to.
   *
   * @param kind the cell the text comes from
   * @param text the text as the article writes it
   * @return the one ship type an RSI store name or the name finds with its source, or {@code null}
   *     when it finds none or several
   */
  @Nullable
  Proposal proposal(@NotNull LoanerTextKind kind, @NotNull String text) {
    boolean ship = kind == LoanerTextKind.SHIP;
    Set<ShipType> byStoreName =
        (ship ? shipStoreNames : loanerStoreNames).getOrDefault(words.shortKey(text), Set.of());
    if (byStoreName.size() == 1) {
      return new Proposal(byStoreName.iterator().next(), LoanerProposalSource.RSI_IDENTITY);
    }
    if (byStoreName.size() > 1) {
      return null;
    }
    ImportShipMatch match =
        ShipTypeMatcher.resolveImport(ship ? shipIndex : loanerIndex, text, null);
    ImportShipMatch.Candidate single = match.single();
    return single == null
        ? null
        : new Proposal(single.canonical(), LoanerProposalSource.NAME_MATCH);
  }

  /**
   * Indexes the ship types of a population by the store-name keys of their RSI identities; under a
   * key a type the P4K retired counts only when no live type holds the key, as in every {@link
   * ShipTypeMatcher} step.
   *
   * @param identities the RSI identities
   * @param byId the ship types by id
   * @param words the manufacturer words the keys drop
   * @param population the ship types the index holds
   * @return the ship types per key
   */
  @NotNull
  private static Map<String, Set<ShipType>> storeNames(
      @NotNull Collection<ShipTypeRsiIdentity> identities,
      @NotNull Map<UUID, ShipType> byId,
      @NotNull ShipManufacturerWords words,
      @NotNull Predicate<ShipType> population) {
    Map<String, Set<ShipType>> index = new HashMap<>();
    for (ShipTypeRsiIdentity identity : identities) {
      ShipType shipType = byId.get(identity.getShipTypeId());
      String key = words.shortKey(identity.getStoreName());
      if (shipType != null && !key.isEmpty() && population.test(shipType)) {
        index.computeIfAbsent(key, _ -> new LinkedHashSet<>()).add(shipType);
      }
    }
    index
        .values()
        .forEach(holders -> {
          if (!holders.stream().allMatch(ShipType::isP4kRetired)) {
            holders.removeIf(ShipType::isP4kRetired);
          }
        });
    return index;
  }

  /**
   * A proposed ship type.
   *
   * @param shipType the ship type
   * @param source where the proposal comes from
   */
  record Proposal(@NotNull ShipType shipType, @NotNull LoanerProposalSource source) {}
}
