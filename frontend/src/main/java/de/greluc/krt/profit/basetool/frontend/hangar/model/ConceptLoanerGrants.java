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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The loaners each concept ship type grants, as the type picker of the ship dialogs names them in
 * the hint „Gewährt Loaner: …" (REQ-HANGAR-042).
 *
 * @param byType the loaner types per concept ship type
 */
public record ConceptLoanerGrants(@NotNull Map<UUID, List<ShipTypeNameDto>> byType) {

  /** No concept ship type grants a loaner, or the grants could not be read. */
  public static final ConceptLoanerGrants NONE = new ConceptLoanerGrants(Map.of());

  /**
   * Copies the map, so the record is immutable.
   *
   * @param byType the loaner types per concept ship type
   */
  public ConceptLoanerGrants {
    byType = Map.copyOf(byType);
  }

  /**
   * Collects the grants the backend lists.
   *
   * @param grants one entry per concept ship type that grants a loaner
   * @return the grants per type
   */
  public static @NotNull ConceptLoanerGrants of(@NotNull Collection<ShipTypeLoanersDto> grants) {
    return new ConceptLoanerGrants(
        grants.stream()
            .collect(
                Collectors.toMap(
                    ShipTypeLoanersDto::shipTypeId,
                    ShipTypeLoanersDto::loaners,
                    (first, _) -> first)));
  }

  /**
   * Names the loaners one ship type grants.
   *
   * @param shipTypeId the ship type
   * @param locale the page locale
   * @return the names separated by a middle dot, or {@code null} when the type grants none
   */
  public @Nullable String namesOf(@Nullable UUID shipTypeId, @Nullable Locale locale) {
    List<ShipTypeNameDto> loaners = shipTypeId == null ? null : byType.get(shipTypeId);
    if (loaners == null || loaners.isEmpty()) {
      return null;
    }
    return loaners.stream().map(t -> t.displayName(locale)).collect(Collectors.joining(" · "));
  }
}
