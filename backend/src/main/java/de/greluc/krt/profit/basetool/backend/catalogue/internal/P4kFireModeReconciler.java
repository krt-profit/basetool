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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_weapon_mode}, a weapon's base values per fire mode and ammunition, in step
 * with the catalogue's items (REQ-P4K-030, ADR-0449). A weapon whose ammunition the catalogue lacks
 * or whose modes it cannot read keeps its list, as does one it does not list.
 */
@Component
class P4kFireModeReconciler
    extends P4kItemListReconciler<P4kItemStats.FireMode, P4kFireModeReconciler.Mode> {

  /** The fire modes of an item. */
  private static final Table<P4kItemStats.FireMode> TABLE =
      new Table<>(
          "weaponModes",
          P4kKind.ITEM.getCatalogueField(),
          P4kItemStatPlaces.FIRE_MODES,
          P4kItemStats.FireMode.class,
          true);

  /** Orders modes by index, then by role: primary, secondary, then without a role. */
  private static final Comparator<Mode> ORDER =
      Comparator.<Mode>comparingInt(mode -> mode.values().modeIndex())
          .thenComparing(
              mode -> mode.values().ammunitionRole(),
              Comparator.nullsLast(Comparator.naturalOrder()));

  /** The beam values of an entry that fires no beam: none stated. */
  private static final P4kItemStats.Beam NO_BEAM = new P4kItemStats.Beam(null, null, null);

  /** The tool values of an entry that fires no tool beam: none stated. */
  private static final P4kItemStats.Tool NO_TOOL =
      new P4kItemStats.Tool(null, null, null, null, null);

  private final GameItemWeaponModeRepository modeRepository;
  private final EntityManager entityManager;

  /**
   * Wires the reconciler to its table.
   *
   * @param modeRepository the stored fire modes
   * @param entityManager the run's entity manager
   */
  P4kFireModeReconciler(
      @NotNull GameItemWeaponModeRepository modeRepository, @NotNull EntityManager entityManager) {
    super(entityManager, TABLE);
    this.modeRepository = modeRepository;
    this.entityManager = entityManager;
  }

  /**
   * One entry of a weapon's list with its origin; a changed origin rewrites the weapon's list like
   * a changed value (REQ-P4K-085).
   *
   * @param values the values
   * @param origin the origin of the item's stats, {@code null} for an unattested row
   */
  record Mode(@NotNull P4kItemStats.FireMode values, @With @Nullable P4kValueOrigin origin) {}

  /**
   * Reports nothing: {@link P4kItemStatReconciler} reports the unreadable cells of an item's stats,
   * the fire modes' included.
   *
   * @param item the catalogue item
   * @param context the run
   */
  @Override
  void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {}

  @Override
  @Nullable
  List<Mode> rows(@NotNull P4kItemDto item) {
    P4kItemStats stats = item.stats();
    if (stats == null) {
      return List.of();
    }
    return P4kItemStatExtractor.fireModesUnstated(stats)
        ? null
        : P4kItemStatExtractor.fireModes(stats).stream()
            .map(mode -> new Mode(mode, stats.origin()))
            .toList();
  }

  @Override
  @NotNull
  P4kItemStats.FireMode entry(@NotNull Mode row) {
    return row.values();
  }

  @Override
  @NotNull
  List<Mode> unattestedRows(@NotNull List<P4kItemStats.FireMode> entries) {
    return entries.stream().map(entry -> new Mode(entry, null)).toList();
  }

  @Override
  @NotNull
  Object key(@NotNull P4kItemStats.FireMode entry) {
    return Arrays.asList(entry.modeIndex(), entry.ammunitionRole());
  }

  @Override
  @NotNull
  Map<UUID, List<Mode>> storedRows() {
    Map<UUID, List<Mode>> stored = new HashMap<>();
    for (GameItemWeaponMode row : modeRepository.findAll(Sort.by("position"))) {
      stored.computeIfAbsent(row.getGameItem().getId(), _ -> new ArrayList<>()).add(read(row));
    }
    return stored;
  }

  @Override
  @NotNull
  List<Mode> storedRows(@NotNull UUID itemId) {
    return modeRepository.findByGameItemIdOrderByPosition(itemId).stream().map(this::read).toList();
  }

  @Override
  @NotNull
  List<Mode> ordered(@NotNull List<Mode> rows) {
    return rows.stream().sorted(ORDER).toList();
  }

  @Override
  @NotNull
  Mode unattested(@NotNull Mode row) {
    return row.withOrigin(null);
  }

  @Override
  void deleteByItems(@NotNull List<UUID> itemIds) {
    modeRepository.deleteByItems(itemIds);
  }

  /**
   * Reads the values of a stored row and releases it from the persistence context.
   *
   * @param row the row
   * @return the values
   */
  @NotNull
  private Mode read(@NotNull GameItemWeaponMode row) {
    entityManager.detach(row);
    P4kItemStats.Beam beam =
        new P4kItemStats.Beam(
            row.getDamagePerSecond(), row.getFullDamageRange(), row.getZeroDamageRange());
    P4kItemStats.Tool tool =
        new P4kItemStats.Tool(
            row.getHealthRepairRate(),
            row.getDamageMapRepairRate(),
            row.getMaterialEfficiency(),
            row.getHealingDoseRate(),
            row.getCollectionRate());
    return new Mode(
        new P4kItemStats.FireMode(
            row.getModeIndex(),
            row.getModeKind(),
            row.getAmmunitionRole(),
            row.getPellets(),
            row.getDamagePerPellet(),
            row.getFireRate(),
            NO_BEAM.equals(beam) ? null : beam,
            NO_TOOL.equals(tool) ? null : tool,
            row.getFlightDistance(),
            row.getDetails()),
        row.getP4kValueOrigin());
  }

  @Override
  @NotNull
  Object entity(@NotNull UUID itemId, int position, @NotNull Mode row) {
    P4kItemStats.FireMode mode = row.values();
    P4kItemStats.Beam beam = Objects.requireNonNullElse(mode.beam(), NO_BEAM);
    P4kItemStats.Tool tool = Objects.requireNonNullElse(mode.tool(), NO_TOOL);
    GameItemWeaponMode entity = new GameItemWeaponMode();
    entity.setGameItem(entityManager.getReference(GameItem.class, itemId));
    entity.setPosition(position);
    entity.setModeIndex(mode.modeIndex());
    entity.setModeKind(mode.kind());
    entity.setAmmunitionRole(mode.ammunitionRole());
    entity.setPellets(mode.pellets());
    entity.setDamagePerPellet(mode.damagePerPellet());
    entity.setFireRate(mode.fireRate());
    entity.setFlightDistance(mode.flightDistance());
    entity.setDamagePerSecond(beam.damagePerSecond());
    entity.setFullDamageRange(beam.fullDamageRange());
    entity.setZeroDamageRange(beam.zeroDamageRange());
    entity.setHealthRepairRate(tool.healthRepairRate());
    entity.setDamageMapRepairRate(tool.damageMapRepairRate());
    entity.setMaterialEfficiency(tool.materialEfficiency());
    entity.setHealingDoseRate(tool.healingDoseRate());
    entity.setCollectionRate(tool.collectionRate());
    entity.setDetails(mode.details());
    entity.setP4kValueOrigin(row.origin());
    return entity;
  }
}
