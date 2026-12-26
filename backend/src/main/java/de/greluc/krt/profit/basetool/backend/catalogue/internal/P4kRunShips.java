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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a ship type holds within a run besides its match keys (REQ-P4K-007): its manufacturer, its
 * pledge mark and what a merged twin leaves it. An APPLY writes them onto the row; a preview, which
 * writes nothing, keeps them here, so its later steps read what the APPLY's do.
 */
@RequiredArgsConstructor
final class P4kRunShips {

  /** The run, which holds the rows' GUIDs, class names and names. */
  @NotNull private final P4kImportContext context;

  /** The manufacturer a preview gives each ship type. */
  private final IdentityHashMap<ShipType, Manufacturer> manufacturers = new IdentityHashMap<>();

  /** The pledge mark a preview gives or takes. */
  private final IdentityHashMap<ShipType, PledgeMark> pledgeMarks = new IdentityHashMap<>();

  /** The id of the row each merged ship type goes into in a preview. */
  private final Map<UUID, UUID> survivors = new HashMap<>();

  /** The twin whose Wiki identity a ship type takes in a preview, by the ship type's id. */
  private final Map<UUID, ShipType> wikiSources = new HashMap<>();

  /** The twin whose UEX identity a ship type takes in a preview, by the ship type's id. */
  private final Map<UUID, ShipType> uexSources = new HashMap<>();

  /** The ship types a twin leaves its loaner-matrix mark in a preview. */
  private final Set<UUID> matrixMarked = new HashSet<>();

  /**
   * The pledge dataset's share of a ship type.
   *
   * @param listed whether the dataset lists the type
   * @param stage RSI's production stage, or {@code null}
   */
  private record PledgeMark(boolean listed, @Nullable RsiProductionStatus stage) {}

  /**
   * Keeps the manufacturer a run leads onto a ship type.
   *
   * @param row the ship type
   * @param manufacturer the manufacturer, or {@code null} when the catalogue names none
   */
  void leadManufacturer(@NotNull ShipType row, @Nullable Manufacturer manufacturer) {
    if (!context.isApply() && manufacturer != null) {
      manufacturers.put(row, manufacturer);
    }
  }

  /**
   * Returns a ship type's manufacturer within the run.
   *
   * @param row the ship type
   * @return the manufacturer, or {@code null}
   */
  @Nullable
  Manufacturer manufacturer(@NotNull ShipType row) {
    Manufacturer led = manufacturers.get(row);
    return led == null ? row.getManufacturer() : led;
  }

  /**
   * Collects the manufacturer words of ship types, by the names and abbreviations their
   * manufacturers hold within the run.
   *
   * @param rows the ship types
   * @return the words
   */
  @NotNull
  ShipManufacturerWords manufacturerWords(@NotNull Collection<ShipType> rows) {
    Set<Manufacturer> makers = Collections.newSetFromMap(new IdentityHashMap<>());
    rows.stream().map(this::manufacturer).filter(Objects::nonNull).forEach(makers::add);
    return ShipManufacturerWords.ofMakers(
        makers.stream()
            .map(maker ->
                new ShipManufacturerWords.MakerNames(
                    context.key(P4kKind.MANUFACTURER, maker, P4kRowKey.NAME, Manufacturer::getName),
                    maker.getNickname(),
                    context.key(
                        P4kKind.MANUFACTURER,
                        maker,
                        P4kRowKey.CLASS_NAME,
                        Manufacturer::getAbbreviation)))
            .toList());
  }

  /**
   * Keeps the merge of a twin, in a preview with what {@link ShipTypeMergeService} hands the
   * survivor.
   *
   * @param twin the ship type merged away
   * @param survivor the ship type that stays
   * @param survivorGuid the P4K GUID the survivor holds once the run is through, or {@code null}
   * @param reason the evidence that both stand for the same game ship
   */
  void merge(
      @NotNull ShipType twin,
      @NotNull ShipType survivor,
      @Nullable UUID survivorGuid,
      @NotNull ShipTypeMergeReason reason) {
    UUID twinId = Objects.requireNonNull(twin.getId());
    UUID survivorId = Objects.requireNonNull(survivor.getId());
    context.mergeAway(P4kKind.SHIP, twinId);
    if (context.isApply()) {
      return;
    }
    survivors.put(twinId, survivorId);
    boolean sameShip = reason.listsTheSurvivorsShip();
    if (ShipTypeMergeService.handsOverWiki(
        twin.getExternalUuid(), wikiUuid(survivor), survivorGuid, sameShip)) {
      wikiSources.put(survivorId, twin);
    }
    if (ShipTypeMergeService.handsOverUex(
        twin.getUexVehicleId(),
        uexSources.getOrDefault(survivorId, survivor).getUexVehicleId(),
        sameShip)) {
      uexSources.put(survivorId, twin);
    }
    if (twin.isLoanerMatrixGrants()) {
      matrixMarked.add(survivorId);
    }
  }

  /**
   * Returns the stored RSI identities as the run's merges leave them: a preview returns a copy of a
   * merged ship type's identity, held by the survivor.
   *
   * @param identities the stored identities
   * @return the identities, in their order
   */
  @NotNull
  List<ShipTypeRsiIdentity> settled(@NotNull List<ShipTypeRsiIdentity> identities) {
    return identities.stream()
        .map(identity -> {
          UUID survivor = survivors.get(identity.getShipTypeId());
          return survivor == null ? identity : heldBy(survivor, identity);
        })
        .toList();
  }

  @NotNull
  private static ShipTypeRsiIdentity heldBy(
      @NotNull UUID shipTypeId, @NotNull ShipTypeRsiIdentity identity) {
    ShipTypeRsiIdentity copy = new ShipTypeRsiIdentity();
    copy.setRsiId(identity.getRsiId());
    copy.setShipTypeId(shipTypeId);
    copy.setSlug(identity.getSlug());
    copy.setStoreName(identity.getStoreName());
    copy.setSource(identity.getSource());
    return copy;
  }

  /**
   * Returns a ship type's Wiki UUID within the run.
   *
   * @param row the ship type
   * @return the UUID, or {@code null}
   */
  @Nullable
  UUID wikiUuid(@NotNull ShipType row) {
    return wikiSources.getOrDefault(row.getId(), row).getExternalUuid();
  }

  /**
   * Whether a merged twin leaves a ship type a live UEX or SC Wiki listing its stored row lacks.
   *
   * @param id the ship type's id
   * @return {@code true} in a preview whose merge hands one over
   */
  boolean gainsListing(@NotNull UUID id) {
    ShipType uex = uexSources.get(id);
    ShipType wiki = wikiSources.get(id);
    return (uex != null && uex.getUexDeletedAt() == null)
        || (wiki != null && wiki.getScwikiSyncedAt() != null && wiki.getScwikiDeletedAt() == null);
  }

  /**
   * Whether the loaner matrix lists a ship type as granting loaners.
   *
   * @param row the ship type
   * @return {@code true} for its own mark and one a merged twin leaves it
   */
  boolean isGrantingLoaners(@NotNull ShipType row) {
    return row.isLoanerMatrixGrants() || matrixMarked.contains(row.getId());
  }

  /**
   * Keeps the pledge mark a run gives or takes.
   *
   * @param row the ship type
   * @param listed whether the pledge dataset lists the type after the run
   * @param stage RSI's production stage, or {@code null}
   */
  void markPledge(@NotNull ShipType row, boolean listed, @Nullable RsiProductionStatus stage) {
    if (!context.isApply()) {
      pledgeMarks.put(row, new PledgeMark(listed, stage));
    }
  }

  /**
   * Returns the status the sources give a ship type within the run (REQ-P4K-081).
   *
   * @param row the ship type
   * @return the status
   */
  @NotNull
  ShipTypeStatus sourcesStatus(@NotNull ShipType row) {
    PledgeMark mark = pledgeMarks.get(row);
    if (mark == null) {
      mark = new PledgeMark(row.isRsiPledgeListed(), row.getRsiProductionStatus());
    }
    return ConceptShips.sourcesStatus(
        isGrantingLoaners(row),
        context.p4kUuid(P4kKind.SHIP, row) != null,
        mark.listed(),
        mark.stage());
  }
}
