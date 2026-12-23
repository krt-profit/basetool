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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a weapon's base values per fire mode and ammunition in {@code game_item_weapon_mode}
 * (REQ-P4K-030, ADR-0449). The catalogue's list replaces the stored one entry by entry in list
 * order, so a position is never held twice within one flush.
 */
@Component
@RequiredArgsConstructor
public class GameItemWeaponModeWriter {

  /** The beam values of an entry that fires no beam: none stated. */
  private static final P4kItemStats.Beam NO_BEAM = new P4kItemStats.Beam(null, null, null);

  /** The tool values of an entry that fires no tool beam: none stated. */
  private static final P4kItemStats.Tool NO_TOOL =
      new P4kItemStats.Tool(null, null, null, null, null);

  private final GameItemWeaponModeRepository repository;

  /**
   * Writes the catalogue's entries of a weapon with their origin, inside the caller's transaction.
   * An empty list removes the stored entries only when {@code removeMissing} holds.
   *
   * @param item the persisted game item
   * @param modes the catalogue's entries in list order
   * @param origin the origin of the item's stats, which every entry takes (REQ-P4K-085)
   * @param stored the item's stored entries, read by the caller
   * @param removeMissing whether the catalogue's items are complete, so a missing list is a fact
   * @return {@code true} when a row changed
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean write(
      @NotNull GameItem item,
      @NotNull List<P4kItemStats.FireMode> modes,
      @NotNull P4kValueOrigin origin,
      @NotNull List<GameItemWeaponMode> stored,
      boolean removeMissing) {
    if (modes.isEmpty() && !removeMissing) {
      return false;
    }
    List<GameItemWeaponMode> current =
        stored.stream().sorted(Comparator.comparingInt(GameItemWeaponMode::getPosition)).toList();
    boolean changed = false;
    for (int position = 0; position < modes.size(); position++) {
      P4kItemStats.FireMode mode = modes.get(position);
      if (position < current.size()) {
        changed |= update(current.get(position), position, mode, origin);
      } else {
        GameItemWeaponMode row = new GameItemWeaponMode();
        row.setGameItem(item);
        update(row, position, mode, origin);
        repository.save(row);
        changed = true;
      }
    }
    for (int position = modes.size(); position < current.size(); position++) {
      repository.delete(current.get(position));
      changed = true;
    }
    return changed;
  }

  /**
   * Reads stored entries back as the catalogue states them.
   *
   * @param stored the entries of one item
   * @return the values in list order
   */
  @NotNull
  static List<P4kItemStats.FireMode> modes(@NotNull List<GameItemWeaponMode> stored) {
    return stored.stream()
        .sorted(Comparator.comparingInt(GameItemWeaponMode::getPosition))
        .map(GameItemWeaponModeWriter::mode)
        .toList();
  }

  @NotNull
  private static P4kItemStats.FireMode mode(@NotNull GameItemWeaponMode row) {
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
    return new P4kItemStats.FireMode(
        row.getModeIndex(),
        row.getModeKind(),
        row.getAmmunitionRole(),
        row.getPellets(),
        row.getDamagePerPellet(),
        row.getFireRate(),
        NO_BEAM.equals(beam) ? null : beam,
        NO_TOOL.equals(tool) ? null : tool,
        row.getFlightDistance(),
        row.getDetails());
  }

  /**
   * Sets an entry's fields to the catalogue's values and their origin.
   *
   * @param row the entry
   * @param position the entry's place in the list
   * @param mode the catalogue's values
   * @param origin the origin of the values
   * @return {@code true} when a field changed
   */
  private static boolean update(
      @NotNull GameItemWeaponMode row,
      int position,
      @NotNull P4kItemStats.FireMode mode,
      @NotNull P4kValueOrigin origin) {
    P4kItemStats.Beam beam = Objects.requireNonNullElse(mode.beam(), NO_BEAM);
    P4kItemStats.Tool tool = Objects.requireNonNullElse(mode.tool(), NO_TOOL);
    boolean same =
        row.getPosition() == position
            && row.getModeIndex() == mode.modeIndex()
            && row.getModeKind() == mode.kind()
            && row.getAmmunitionRole() == mode.ammunitionRole()
            && Objects.equals(row.getPellets(), mode.pellets())
            && Objects.equals(row.getDamagePerPellet(), mode.damagePerPellet())
            && Objects.equals(row.getFireRate(), mode.fireRate())
            && Objects.equals(row.getFlightDistance(), mode.flightDistance())
            && Objects.equals(row.getDamagePerSecond(), beam.damagePerSecond())
            && Objects.equals(row.getFullDamageRange(), beam.fullDamageRange())
            && Objects.equals(row.getZeroDamageRange(), beam.zeroDamageRange())
            && Objects.equals(row.getHealthRepairRate(), tool.healthRepairRate())
            && Objects.equals(row.getDamageMapRepairRate(), tool.damageMapRepairRate())
            && Objects.equals(row.getMaterialEfficiency(), tool.materialEfficiency())
            && Objects.equals(row.getHealingDoseRate(), tool.healingDoseRate())
            && Objects.equals(row.getCollectionRate(), tool.collectionRate())
            && Objects.equals(row.getDetails(), mode.details())
            && row.getP4kValueOrigin() == origin;
    if (same) {
      return false;
    }
    row.setPosition(position);
    row.setModeIndex(mode.modeIndex());
    row.setModeKind(mode.kind());
    row.setAmmunitionRole(mode.ammunitionRole());
    row.setPellets(mode.pellets());
    row.setDamagePerPellet(mode.damagePerPellet());
    row.setFireRate(mode.fireRate());
    row.setFlightDistance(mode.flightDistance());
    row.setDamagePerSecond(beam.damagePerSecond());
    row.setFullDamageRange(beam.fullDamageRange());
    row.setZeroDamageRange(beam.zeroDamageRange());
    row.setHealthRepairRate(tool.healthRepairRate());
    row.setDamageMapRepairRate(tool.damageMapRepairRate());
    row.setMaterialEfficiency(tool.materialEfficiency());
    row.setHealingDoseRate(tool.healingDoseRate());
    row.setCollectionRate(tool.collectionRate());
    row.setDetails(mode.details());
    row.setP4kValueOrigin(origin);
    return true;
  }
}
