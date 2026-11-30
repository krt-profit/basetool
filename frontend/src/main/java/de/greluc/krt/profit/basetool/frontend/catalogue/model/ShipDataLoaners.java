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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The column „Loaner" of {@code /ship-data} (REQ-ADMIN-001): per ship type the loaners it grants
 * („Gewährt", by the loaner's name) and the types it is a loaner for („Loaner für", by the granting
 * type's name), from one read of the pairs.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ShipDataLoaners {

  /** The column while the read failed: no type has an entry, and the page warns. */
  public static final ShipDataLoaners UNAVAILABLE = new ShipDataLoaners(Map.of(), Map.of(), false);

  /** The pairs by granting type, each list by the loaner's name. */
  private final @NotNull @Unmodifiable Map<UUID, List<ShipTypeLoanerPairDto>> byGranting;

  /** The pairs by loaner type, each list by the granting type's name. */
  private final @NotNull @Unmodifiable Map<UUID, List<ShipTypeLoanerPairDto>> byLoaner;

  /** Whether the pairs were read; {@code false} only for {@link #UNAVAILABLE}. */
  private final boolean available;

  /**
   * Builds the column from the pairs the backend returned.
   *
   * @param pairs every pair the reader may see
   * @return the column
   */
  public static @NotNull ShipDataLoaners of(@NotNull Collection<ShipTypeLoanerPairDto> pairs) {
    return new ShipDataLoaners(
        indexed(pairs, pair -> pair.shipType().id(), pair -> pair.loanerType().name()),
        indexed(pairs, pair -> pair.loanerType().id(), pair -> pair.shipType().name()),
        true);
  }

  /**
   * Lists the pairs a ship type grants, by the loaner's name.
   *
   * @param shipTypeId the row's ship type
   * @return its pairs as the granting type, empty for none
   */
  public @NotNull @Unmodifiable List<ShipTypeLoanerPairDto> grants(@NotNull UUID shipTypeId) {
    return byGranting.getOrDefault(shipTypeId, List.of());
  }

  /**
   * Lists the pairs that lend a ship type, by the granting type's name.
   *
   * @param shipTypeId the row's ship type
   * @return its pairs as the loaner type, empty for none
   */
  public @NotNull @Unmodifiable List<ShipTypeLoanerPairDto> loanerFor(@NotNull UUID shipTypeId) {
    return byLoaner.getOrDefault(shipTypeId, List.of());
  }

  /**
   * Whether the pairs were read, so an empty cell means „–" rather than unknown.
   *
   * @return {@code false} while the read failed
   */
  public boolean available() {
    return available;
  }

  /**
   * Groups the pairs by one of their types and sorts each group by the other type's name.
   *
   * @param pairs the pairs
   * @param key the type a row looks the group up by
   * @param name the name a group is sorted by
   * @return the groups
   */
  private static @NotNull @Unmodifiable Map<UUID, List<ShipTypeLoanerPairDto>> indexed(
      @NotNull Collection<ShipTypeLoanerPairDto> pairs,
      @NotNull Function<ShipTypeLoanerPairDto, UUID> key,
      @NotNull Function<ShipTypeLoanerPairDto, String> name) {
    Comparator<ShipTypeLoanerPairDto> byName =
        Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER);
    return pairs.stream()
        .collect(
            Collectors.collectingAndThen(
                Collectors.groupingBy(
                    key,
                    Collectors.collectingAndThen(
                        Collectors.toList(), group -> group.stream().sorted(byName).toList())),
                Map::copyOf));
  }
}
