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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGrid;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGridRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightController;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightControllerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissileRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControlRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutput;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutputRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignature;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignatureRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDraw;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDrawRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps the tables a ship loadout is calculated from in step with the catalogue (REQ-P4K-119), and
 * moves their rows when two items merge.
 */
@Component
class P4kLoadoutValueReconciler {

  /** One reconciler per table. */
  private final List<P4kItemValueReconciler<?, ?>> tables;

  /**
   * Wires the reconcilers to their tables.
   *
   * @param cargoGrids the cargo grids
   * @param missiles the missiles' explosions
   * @param outputs the power and coolant the items generate
   * @param signatures the items' signatures
   * @param controllers the speed and rotation limits
   * @param pilotControls whether the pilot can fire the turrets
   * @param unstatedDraws whether the items draw a resource without a stated amount
   * @param entityManager the run's entity manager
   */
  P4kLoadoutValueReconciler(
      @NotNull GameItemCargoGridRepository cargoGrids,
      @NotNull GameItemMissileRepository missiles,
      @NotNull GameItemResourceOutputRepository outputs,
      @NotNull GameItemSignatureRepository signatures,
      @NotNull GameItemFlightControllerRepository controllers,
      @NotNull GameItemPilotControlRepository pilotControls,
      @NotNull GameItemUnstatedDrawRepository unstatedDraws,
      @NotNull EntityManager entityManager) {
    tables =
        List.of(
            new P4kItemValueReconciler<>(
                GameItemCargoGrid.class,
                cargoGrids,
                entityManager,
                P4kCatalogue.CARGO_GRIDS,
                P4kItemLoadoutValues::cargoGrid,
                GameItemCargoGrid::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemMissile.class,
                missiles,
                entityManager,
                P4kCatalogue.MISSILES,
                P4kItemLoadoutValues::missile,
                GameItemMissile::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemResourceOutput.class,
                outputs,
                entityManager,
                P4kCatalogue.RESOURCE_OUTPUT,
                P4kItemLoadoutValues::resourceOutput,
                GameItemResourceOutput::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemSignature.class,
                signatures,
                entityManager,
                P4kCatalogue.SIGNATURES,
                P4kItemLoadoutValues::signature,
                GameItemSignature::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemFlightController.class,
                controllers,
                entityManager,
                P4kCatalogue.FLIGHT_CONTROLLERS,
                P4kItemLoadoutValues::flight,
                GameItemFlightController::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemPilotControl.class,
                pilotControls,
                entityManager,
                P4kCatalogue.PILOT_CONTROL,
                P4kItemLoadoutValues::pilotControl,
                GameItemPilotControl::new,
                false),
            new P4kItemValueReconciler<>(
                GameItemUnstatedDraw.class,
                unstatedDraws,
                entityManager,
                P4kCatalogue.UNSTATED_DRAW,
                P4kItemLoadoutValues::unstatedDraw,
                GameItemUnstatedDraw::new,
                true));
  }

  /**
   * Reconciles every table of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    tables.forEach(table -> table.reconcile(catalogue, context));
  }

  /**
   * Gives the retired item's rows to the survivor of a merge where it has none.
   *
   * @param retiredId the retired item
   * @param survivorId the surviving item
   * @return the rows given to the survivor
   */
  int reassign(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    return tables.stream().mapToInt(table -> table.reassign(retiredId, survivorId)).sum();
  }
}
