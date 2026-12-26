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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How the member got the part of a slot, as the slot's panel asks for it (REQ-LOADOUT-007).
 *
 * @param itemId the part
 * @param acquisition how the member got it
 * @param blueprintOwned whether the member owns its blueprint, or {@code null} when that is not
 *     known
 * @param blueprints the blueprints to choose from, none unless the part has several
 * @param blueprintMissing whether one of them has to be chosen before the loadout can be saved
 * @param madeFrom the P4K GUID of the blueprint the qualities belong to, or {@code null} without
 *     one
 * @param qualities the qualities of a crafted part
 * @param outdated whether a stored quality or its blueprint left the game, so it does not count
 */
public record ProvenancePanel(
    @NotNull UUID itemId,
    @NotNull Acquisition acquisition,
    @Nullable Boolean blueprintOwned,
    @NotNull @Unmodifiable List<BlueprintOption> blueprints,
    boolean blueprintMissing,
    @Nullable UUID madeFrom,
    @NotNull @Unmodifiable List<QualityField> qualities,
    boolean outdated) {

  /**
   * Copies the lists.
   *
   * @param itemId the part
   * @param acquisition how the member got it
   * @param blueprintOwned whether the member owns its blueprint
   * @param blueprints the blueprints to choose from
   * @param blueprintMissing whether one of them has to be chosen
   * @param madeFrom the blueprint the qualities belong to
   * @param qualities the qualities of a crafted part
   * @param outdated whether a stored quality does not count
   */
  public ProvenancePanel {
    blueprints = List.copyOf(blueprints);
    qualities = List.copyOf(qualities);
  }

  /**
   * Tells whether the part is crafted.
   *
   * @return {@code true} when it can have a blueprint and qualities
   */
  public boolean crafted() {
    return acquisition == Acquisition.CRAFTED;
  }

  /**
   * A blueprint to choose.
   *
   * @param guid its P4K GUID
   * @param name its name, or {@code null} without one
   * @param number its place among the part's blueprints, from 1
   * @param chosen whether the part was made from it
   */
  public record BlueprintOption(
      @NotNull UUID guid, @Nullable String name, int number, boolean chosen) {}

  /**
   * The quality of one recipe position.
   *
   * @param position the position as JSON
   * @param name the name of its ingredient slot, or {@code null} without one
   * @param number its place in the recipe, from 1
   * @param numbered whether another position has the same name, so the number has to tell them
   *     apart
   * @param quality the stated quality, or {@code null} without one
   */
  public record QualityField(
      @NotNull String position,
      @Nullable String name,
      int number,
      boolean numbered,
      @Nullable Integer quality) {}
}
