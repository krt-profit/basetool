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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loaners every concept ship type grants at one point of a catalogue trigger (REQ-HANGAR-013,
 * ADR-0421 amendment 2): each concept type with the loaner types it grants, a type granting none
 * included, so a type that becomes or stops being a concept ship differs as well.
 *
 * @param byConceptType the granted loaner types by concept ship type
 */
public record ConceptShipGrants(@NotNull @Unmodifiable Map<UUID, Set<UUID>> byConceptType) {

  /**
   * Copies the grants so the snapshot stays immutable.
   *
   * @param byConceptType the granted loaner types by concept ship type
   */
  public ConceptShipGrants {
    Map<UUID, Set<UUID>> copy = new HashMap<>();
    byConceptType.forEach((type, loaners) -> copy.put(type, Set.copyOf(loaners)));
    byConceptType = Map.copyOf(copy);
  }

  /**
   * Builds the grants from the concept ship types and the pairs they grant.
   *
   * @param conceptTypes every concept ship type
   * @param granted the pairs those types grant
   * @return the grants by concept type
   */
  static @NotNull ConceptShipGrants of(
      @NotNull Collection<UUID> conceptTypes, @NotNull Collection<LoanerPair> granted) {
    Map<UUID, Set<UUID>> byConceptType = new HashMap<>();
    conceptTypes.forEach(type -> byConceptType.put(type, new HashSet<>()));
    granted.forEach(pair ->
        byConceptType
            .computeIfAbsent(pair.shipTypeId(), _ -> new HashSet<>())
            .add(pair.loanerTypeId()));
    return new ConceptShipGrants(byConceptType);
  }

  /**
   * Lists the concept ship types.
   *
   * @return every concept ship type, those granting nothing included
   */
  @NotNull
  @Unmodifiable
  Set<UUID> conceptTypes() {
    return byConceptType.keySet();
  }

  /**
   * Lists the types these grants regrant against earlier ones: a concept type whose loaners differ,
   * or a type that is a concept ship in only one of the two.
   *
   * @param before the earlier grants
   * @return the regranted types
   */
  @NotNull
  @Unmodifiable
  Set<UUID> changedSince(@NotNull ConceptShipGrants before) {
    Set<UUID> types = new HashSet<>(byConceptType.keySet());
    types.addAll(before.byConceptType.keySet());
    return types.stream()
        .filter(type -> !Objects.equals(byConceptType.get(type), before.byConceptType.get(type)))
        .collect(Collectors.toUnmodifiableSet());
  }
}
