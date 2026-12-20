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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import java.util.EnumSet;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/**
 * Which item fact groups lose a value the catalogue no longer carries: every group of complete
 * items, the vehicle armour only when its own dataset is complete too (REQ-P4K-111).
 */
class P4kItemStatReconcilerFactGroupsTest {

  @NotNull
  private static P4kCatalogueHead head(@NotNull String vehicleArmor) {
    return new P4kCatalogueHead(
        null,
        null,
        Map.of(P4kCatalogue.VEHICLE_ARMOR, new P4kKindCompleteness(vehicleArmor, null)),
        true);
  }

  @Test
  void completeItemsAndVehicleArmour_completeEveryGroup() {
    assertThat(P4kItemStatReconciler.completeFactGroups(head(P4kKindCompleteness.COMPLETE), true))
        .isEqualTo(EnumSet.allOf(GameItemFactGroup.class));
  }

  @Test
  void aPartialVehicleArmour_keepsItsGroupOnly() {
    assertThat(P4kItemStatReconciler.completeFactGroups(head(P4kKindCompleteness.PARTIAL), true))
        .isEqualTo(EnumSet.complementOf(EnumSet.of(GameItemFactGroup.VEHICLE_ARMOR)));
  }

  @Test
  void partialItems_completeNoGroup() {
    assertThat(P4kItemStatReconciler.completeFactGroups(head(P4kKindCompleteness.COMPLETE), false))
        .isEmpty();
  }
}
