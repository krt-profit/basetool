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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeReferenceParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaner pair overrides' ship type references (REQ-HANGAR-038): the types an override names on
 * either side. They keep a type from retiring (REQ-P4K-052) and move onto the ship type that stays
 * when two are merged (REQ-DATA-042). Where both carry an override of one pair, the survivor's
 * stays and the merged one's goes; a survivor's pair set back to automatic carries no state and
 * takes the merged one's. A pair that would name the survivor on both sides goes. The merge's own
 * audit event counts every changed row, and the merge reconciles the members afterwards.
 */
@Component
@Order(20)
@RequiredArgsConstructor
public class LoanerPairOverrideShipTypeReferences
    implements ShipTypeReferenceParticipant, ShipTypeReassignmentParticipant {

  private final LoanerPairOverrideRepository overrides;
  private final CatalogueAdminLiveSync liveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Set<UUID> referencedShipTypes(@NotNull Collection<UUID> shipTypeIds) {
    return shipTypeIds.isEmpty() ? Set.of() : overrides.findNamedShipTypes(shipTypeIds);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int reassignShipType(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    List<LoanerPairOverride> naming = overrides.findNaming(retiredId);
    if (naming.isEmpty()) {
      return 0;
    }
    for (LoanerPairOverride override : naming) {
      move(override, retiredId, survivorId);
    }
    overrides.flush();
    liveSync.loanerMatrixChanged();
    return naming.size();
  }

  /**
   * Moves one override onto the survivor, or lets it go where the survivor's own pair keeps its
   * state.
   *
   * @param override the override naming the retired type
   * @param retiredId the ship type merged away
   * @param survivorId the ship type that stays
   */
  private void move(
      @NotNull LoanerPairOverride override, @NotNull UUID retiredId, @NotNull UUID survivorId) {
    LoanerPair pair = override.pair();
    LoanerPair moved =
        new LoanerPair(
            pair.shipTypeId().equals(retiredId) ? survivorId : pair.shipTypeId(),
            pair.loanerTypeId().equals(retiredId) ? survivorId : pair.loanerTypeId());
    if (moved.shipTypeId().equals(moved.loanerTypeId())) {
      overrides.delete(override);
      return;
    }
    LoanerPairOverride survivors =
        overrides
            .findByShipTypeIdAndLoanerTypeId(moved.shipTypeId(), moved.loanerTypeId())
            .orElse(null);
    if (survivors == null) {
      override.repoint(retiredId, survivorId);
      return;
    }
    if (!survivors.getSetting().overrides()) {
      survivors.change(override.getSetting());
    }
    overrides.delete(override);
  }
}
