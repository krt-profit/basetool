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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Pageable;

/**
 * The Lager entries of one material or game item at a place, in one org unit (REQ-MAP-020).
 *
 * @param key what is summed
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param unit what the amount counts
 * @param orgUnit the shorthand of the org unit, or {@code null} for own stock
 * @param amount the sum
 * @param ownAmount the caller's part of it
 * @param entries how many entries there are
 * @param ownEntries the caller's part of them
 */
record LagerMapStack(
    @NotNull Key key,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull MapStockUnit unit,
    @Nullable String orgUnit,
    double amount,
    double ownAmount,
    long entries,
    long ownEntries) {

  private static final Comparator<LagerMapStack> BY_NAME =
      Comparator.comparing(LagerMapStack::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(
              LagerMapStack::orgUnit, Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
          .thenComparing(stack -> stack.key().subjectId());

  /**
   * What one row sums.
   *
   * @param subjectId the material or game item
   * @param orgUnitId the org unit, or {@code null} for own stock
   */
  record Key(@NotNull UUID subjectId, @Nullable UUID orgUnitId) {}

  /**
   * Reads the caller's own stacks, whatever org unit they belong to.
   *
   * @param materials the material stacks
   * @param items the game-item stacks
   * @return the stacks, not summed
   */
  @NotNull
  static Stream<LagerMapStack> own(
      @NotNull List<InventoryStackAggregate> materials,
      @NotNull List<InventoryItemStackAggregate> items) {
    return Stream.concat(
        materials.stream()
            .map(one -> of(one.material(), null, one.totalAmount(), one.entryCount(), false)),
        items.stream()
            .map(one -> of(one.gameItem(), null, one.totalAmount(), one.entryCount(), false)));
  }

  /**
   * Reads the stacks of org units and marks the caller's own.
   *
   * @param materials the material stacks
   * @param items the game-item stacks
   * @param callerId the caller
   * @return the stacks, not summed
   */
  @NotNull
  static Stream<LagerMapStack> ofUnits(
      @NotNull List<InventoryStackAggregate> materials,
      @NotNull List<InventoryItemStackAggregate> items,
      @NotNull UUID callerId) {
    return Stream.concat(
        materials.stream()
            .map(one ->
                of(
                    one.material(),
                    one.owningOrgUnit(),
                    one.totalAmount(),
                    one.entryCount(),
                    callerId.equals(one.user().getId()))),
        items.stream()
            .map(one ->
                of(
                    one.gameItem(),
                    one.owningOrgUnit(),
                    one.totalAmount(),
                    one.entryCount(),
                    callerId.equals(one.user().getId()))));
  }

  /**
   * Counts the entries of stacks by place.
   *
   * @param materials the material stacks
   * @param items the game-item stacks
   * @return the places with their number of entries
   */
  @NotNull
  @Unmodifiable
  static List<MapStockCount> places(
      @NotNull List<InventoryStackAggregate> materials,
      @NotNull List<InventoryItemStackAggregate> items) {
    Map<UUID, Long> entries = new HashMap<>();
    materials.forEach(one -> entries.merge(one.location().getId(), one.entryCount(), Long::sum));
    items.forEach(one -> entries.merge(one.location().getId(), one.entryCount(), Long::sum));
    return entries.entrySet().stream()
        .map(place -> new MapStockCount(place.getKey(), place.getValue()))
        .toList();
  }

  /**
   * Sums the stacks to one row per material or item and org unit, by name.
   *
   * @param stacks the stacks
   * @param page the page of rows
   * @param allUnits whether the stacks come from all of the caller's org units
   * @return the page
   */
  @NotNull
  static MapStockPage page(
      @NotNull Stream<LagerMapStack> stacks, @NotNull Pageable page, boolean allUnits) {
    Map<Key, LagerMapStack> sums = new LinkedHashMap<>();
    stacks.forEach(stack -> sums.merge(stack.key(), stack, LagerMapStack::plus));
    return new MapStockPage(
        sums.values().stream()
            .sorted(BY_NAME)
            .skip(page.getOffset())
            .limit(page.getPageSize())
            .map(LagerMapStack::row)
            .toList(),
        sums.size(),
        sums.values().stream().mapToLong(LagerMapStack::entries).sum(),
        sums.values().stream().mapToLong(LagerMapStack::ownEntries).sum(),
        allUnits);
  }

  @NotNull
  private static LagerMapStack of(
      @NotNull Material material,
      @Nullable OrgUnit orgUnit,
      double amount,
      long entries,
      boolean own) {
    return of(
        Objects.requireNonNull(material.getId()),
        material.getName(),
        material.getNameDe(),
        material.getQuantityType() == QuantityType.PIECE ? MapStockUnit.PIECE : MapStockUnit.SCU,
        orgUnit,
        amount,
        entries,
        own);
  }

  @NotNull
  private static LagerMapStack of(
      @NotNull GameItem item, @Nullable OrgUnit orgUnit, double amount, long entries, boolean own) {
    return of(
        Objects.requireNonNull(item.getId()),
        item.getName(),
        item.getNameDe(),
        MapStockUnit.PIECE,
        orgUnit,
        amount,
        entries,
        own);
  }

  @NotNull
  private static LagerMapStack of(
      @NotNull UUID subjectId,
      @NotNull String name,
      @Nullable String nameDe,
      @NotNull MapStockUnit unit,
      @Nullable OrgUnit orgUnit,
      double amount,
      long entries,
      boolean own) {
    return new LagerMapStack(
        new Key(subjectId, orgUnit == null ? null : orgUnit.getId()),
        name,
        nameDe,
        unit,
        orgUnit == null ? null : orgUnit.getShorthand(),
        amount,
        own ? amount : 0,
        entries,
        own ? entries : 0);
  }

  @NotNull
  private LagerMapStack plus(@NotNull LagerMapStack other) {
    return new LagerMapStack(
        key,
        name,
        nameDe,
        unit,
        orgUnit,
        amount + other.amount,
        ownAmount + other.ownAmount,
        entries + other.entries,
        ownEntries + other.ownEntries);
  }

  @NotNull
  private MapStockRow row() {
    return MapStockRow.builder()
        .name(name)
        .nameDe(nameDe)
        .amount(amount)
        .unit(unit)
        .ownAmount(ownAmount > 0 ? ownAmount : null)
        .orgUnit(orgUnit)
        .build();
  }
}
