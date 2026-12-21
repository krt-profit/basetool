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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintPoolFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code blueprint-pools} (REQ-CATX-020): one row per pool with
 * every slot in the catalogue's order; the public variant carries a slot only when the unencrypted
 * game data attests it, and only pools with at least one such value or slot. Each variant marks the
 * corrected values it delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogBlueprintPoolRows implements ExchangeCatalogRowSource {

  /** Orders the pools by their id's text. */
  private static final Comparator<CatalogueBlueprintPoolFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueBlueprintReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.BLUEPRINT_POOLS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueBlueprintPoolFacts> sorted = new ArrayList<>(reader.allPools());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.BLUEPRINT_POOL);
    return switch (variant) {
      case MEMBER -> sorted.stream().map(pool -> memberRow(pool, byRecord)).toList();
      case PUBLIC ->
          sorted.stream().map(pool -> publicRow(pool, byRecord)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a pool to its member row, every slot whatever its origin.
   *
   * @param pool the pool
   * @param byRecord the pool records' corrections by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogBlueprintPoolDto memberRow(
      @NotNull CatalogueBlueprintPoolFacts pool,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(pool);
    ExchangeCatalogRetiredDto retired = state.retired();
    List<Integer> delivered = IntStream.range(0, pool.slots().size()).boxed().toList();
    return new ExchangeCatalogBlueprintPoolDto(
        pool.id(),
        pool.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        pool.className().value(),
        pool.totalWeight().value(),
        slots(pool, delivered),
        ExchangeCatalogCorrections.member(
            ExchangeCatalogCorrections.of(byRecord, pool.p4kUuid(), pool.p4kDeletedAt()),
            new ExchangeCatalogBlueprintPoolPlacement(pool, delivered, false)));
  }

  /**
   * Maps a pool to its public row: none for a pool a review hid, or without a single unencrypted
   * value or slot. The correction markers never make a row public.
   *
   * @param pool the pool
   * @param byRecord the pool records' corrections by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogBlueprintPoolPublicDto> publicRow(
      @NotNull CatalogueBlueprintPoolFacts pool,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(pool);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    List<Integer> delivered =
        IntStream.range(0, pool.slots().size())
            .filter(index -> pool.slots().get(index).origin() == P4kValueOrigin.UNENCRYPTED)
            .boxed()
            .toList();
    if (delivered.isEmpty()
        && !pool.className().unencrypted()
        && !pool.totalWeight().unencrypted()) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogBlueprintPoolPublicDto(
            pool.id(),
            pool.p4kUuid(),
            state.retired(),
            pool.className().unencryptedValue(),
            pool.totalWeight().unencryptedValue(),
            slots(pool, delivered),
            ExchangeCatalogCorrections.publicOf(
                ExchangeCatalogCorrections.of(byRecord, pool.p4kUuid(), pool.p4kDeletedAt()),
                new ExchangeCatalogBlueprintPoolPlacement(pool, delivered, true))));
  }

  /**
   * Maps the delivered slots, each keeping its index in the pool's slot list.
   *
   * @param pool the pool
   * @param delivered the slot indices the row delivers
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogBlueprintPoolSlotDto> slots(
      @NotNull CatalogueBlueprintPoolFacts pool, @NotNull List<Integer> delivered) {
    return delivered.stream()
        .map(index -> {
          CatalogueBlueprintPoolFacts.Slot slot = pool.slots().get(index);
          return new ExchangeCatalogBlueprintPoolSlotDto(
              index, slot.blueprintId(), slot.blueprintGuid(), slot.weight());
        })
        .toList();
  }

  /**
   * Derives a pool's source state; only the P4K knows a pool.
   *
   * @param pool the pool
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueBlueprintPoolFacts pool) {
    return new ExchangeCatalogRowState(
        true, pool.p4kHiddenAt(), pool.p4kDeletedAt(), false, null, null);
  }
}
