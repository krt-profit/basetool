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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The RSI step of the P4K ship match (REQ-P4K-087): an active {@code shipStoreSlugs} binding ties
 * its ship GUID to the one stored ship type holding the binding's RSI identity.
 */
class P4kShipRsiBindingTest {

  private static final UUID GUID = UUID.fromString("09c9fa95-5b5a-4200-9ff8-3b288df9925b");

  private final ShipType held = row("Argo ATLS");
  private final ShipType other = row("Argo ATLS GEO");

  @Test
  void anActiveBinding_mapsItsGuidToTheRowHoldingItsRsiId() {
    P4kShipRsiBinding binding =
        P4kShipRsiBinding.of(
            List.of(binding(277, GUID.toString(), false)),
            List.of(identity(277, held), identity(278, other)),
            List.of(held, other));

    assertThat(binding.rowBoundTo(GUID)).contains(held);
    assertThat(binding.rowBoundTo(UUID.randomUUID())).isEmpty();
  }

  @Test
  void twoBindingsOfOneGuidWhoseRsiIdsOneRowHolds_mapToThatRow() {
    P4kShipRsiBinding binding =
        P4kShipRsiBinding.of(
            List.of(binding(277, GUID.toString(), false), binding(279, GUID.toString(), null)),
            List.of(identity(277, held), identity(279, held)),
            List.of(held, other));

    assertThat(binding.rowBoundTo(GUID)).contains(held);
  }

  @Test
  void aRetiredBinding_aBindingWithoutRsiIdOrGuid_andAnIdentityOfAnUnconsideredRow_giveNoRow() {
    ShipType unconsidered = row("Argo ATLS IKTI");
    List<ShipTypeRsiIdentity> identities =
        List.of(identity(277, held), identity(278, other), identity(280, unconsidered));
    List<ShipType> stored = List.of(held, other);

    assertThat(
            P4kShipRsiBinding.of(List.of(binding(277, GUID.toString(), true)), identities, stored)
                .rowBoundTo(GUID))
        .isEmpty();
    assertThat(
            P4kShipRsiBinding.of(List.of(binding(null, GUID.toString(), false)), identities, stored)
                .rowBoundTo(GUID))
        .isEmpty();
    assertThat(
            P4kShipRsiBinding.of(List.of(binding(277, "not-a-guid", false)), identities, stored)
                .rowBoundTo(GUID))
        .isEmpty();
    assertThat(
            P4kShipRsiBinding.of(List.of(binding(280, GUID.toString(), false)), identities, stored)
                .rowBoundTo(GUID))
        .isEmpty();
  }

  @Test
  void bindingsOfOneGuidWhoseRsiIdsTwoRowsHold_giveNoRow() {
    P4kShipRsiBinding binding =
        P4kShipRsiBinding.of(
            List.of(binding(277, GUID.toString(), false), binding(278, GUID.toString(), false)),
            List.of(identity(277, held), identity(278, other)),
            List.of(held, other));

    assertThat(binding.rowBoundTo(GUID)).isEmpty();
  }

  @NotNull
  private static ShipType row(@NotNull String name) {
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setName(name);
    return row;
  }

  @NotNull
  private static ShipTypeRsiIdentity identity(int rsiId, @NotNull ShipType row) {
    ShipTypeRsiIdentity identity = new ShipTypeRsiIdentity();
    identity.setRsiId(rsiId);
    identity.setShipTypeId(row.getId());
    identity.setSource(RsiIdentitySource.STORE_SLUGS);
    return identity;
  }

  @NotNull
  private static P4kShipStoreSlug binding(
      @Nullable Integer rsiId, @Nullable String shipGuid, @Nullable Boolean retired) {
    return new P4kShipStoreSlug(rsiId, "ATLS", "ATLS", shipGuid, retired, Map.of());
  }
}
