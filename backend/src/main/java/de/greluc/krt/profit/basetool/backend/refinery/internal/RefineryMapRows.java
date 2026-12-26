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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockState;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** Shows refinery orders that are not yet picked up as rows of the starmap's stock. */
@Component
@RequiredArgsConstructor
class RefineryMapRows {

  /** The statuses of the orders that still lie at the refinery. */
  static final @Unmodifiable List<RefineryOrderStatus> STATUSES =
      List.of(RefineryOrderStatus.OPEN, RefineryOrderStatus.IN_PROGRESS);

  private static final Sort BY_END = Sort.by("endsAt", "id");

  private final Clock clock;

  /**
   * Filters the order lists to a place.
   *
   * @param placeId the storage place
   * @return the filter
   */
  @NotNull
  static RefineryOrderFilter at(@NotNull UUID placeId) {
    return new RefineryOrderFilter(STATUSES, false, null, placeId);
  }

  /**
   * Orders a page by the end of the runs.
   *
   * @param page the page, without a sort
   * @return the page, sorted
   */
  @NotNull
  static Pageable byEnd(@NotNull Pageable page) {
    return PageRequest.of(page.getPageNumber(), page.getPageSize(), BY_END);
  }

  /**
   * Shows a page of orders by the materials they yield.
   *
   * @param orders the orders
   * @param withUnit whether a row names its org unit
   * @return the rows
   */
  @NotNull
  List<MapStockRow> of(@NotNull Page<RefineryOrder> orders, boolean withUnit) {
    Instant now = clock.instant();
    return orders.stream().map(order -> row(order, withUnit, now)).toList();
  }

  @NotNull
  private static MapStockRow row(
      @NotNull RefineryOrder order, boolean withUnit, @NotNull Instant now) {
    Instant end = order.getEndsAt();
    OrgUnit unit = withUnit ? order.getOwningOrgUnit() : null;
    return MapStockRow.builder()
        .name(materials(order, Material::getName))
        .nameDe(
            materials(
                order,
                material -> Objects.requireNonNullElse(material.getNameDe(), material.getName())))
        .orgUnit(unit == null ? null : unit.getShorthand())
        .state(end != null && end.isAfter(now) ? MapStockState.RUNNING : MapStockState.READY)
        .dueAt(end)
        .build();
  }

  @NotNull
  private static String materials(
      @NotNull RefineryOrder order, @NotNull Function<Material, String> name) {
    return order.getGoods().stream()
        .map(good -> Objects.requireNonNullElse(good.getOutputMaterial(), good.getInputMaterial()))
        .distinct()
        .sorted(Comparator.comparing(Material::getName))
        .map(name)
        .collect(Collectors.joining(", "));
  }
}
