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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.ABSENT;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.component;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.encrypted;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPool;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPoolKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** A ship's resource network states its power pools in slot order. */
class P4kReducedPowerPoolsTest {

  private static final String SHIP = "00000000-0000-4000-8000-000000004449";

  /** A slot the ship leaves empty. */
  private static final String EMPTY_SLOT =
      "{\"state\":\"null\",\"value\":null,\"containsEncryptedSource\":false}";

  private final P4kReducedPowerPools pools = new P4kReducedPowerPools();

  @Test
  void theFixedAndDynamicPools_keepTheirSlot_andAnEmptySlotHasNone() {
    pools.accept(
        network(
            cell("false"),
            pool("FixedPowerPool", cell("4"), ABSENT),
            EMPTY_SLOT,
            pool("DynamicPowerPool", ABSENT, cell("-1"))));

    assertThat(pools.of(SHIP))
        .isEqualTo(
            new P4kComponentValue<>(
                new ShipPowerPools(
                    false,
                    List.of(
                        new PowerPool(0, PowerPoolKind.FIXED, "WeaponGun", 4, null),
                        new PowerPool(2, PowerPoolKind.DYNAMIC, "WeaponGun", null, -1))),
                P4kValueOrigin.UNENCRYPTED,
                Set.of()));
  }

  @Test
  void aShipWithoutPools_statesAnEmptyList_andOneWithoutANetworkNothing() {
    pools.accept(network(cell("true")));

    assertThat(pools.of(SHIP).value()).isEqualTo(new ShipPowerPools(true, List.of()));
    assertThat(pools.of("00000000-0000-4000-8000-000000000000")).isNull();
    assertThat(pools.of(null)).isNull();
  }

  @Test
  void anEncryptedPool_makesThePoolsEncrypted() {
    pools.accept(network(cell("false"), pool("FixedPowerPool", encrypted("4"), ABSENT)));

    assertThat(pools.of(SHIP).origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anUnknownKindOfPool_isReportedWithItsSlot() {
    pools.accept(network(cell("false"), pool("SharedPowerPool", ABSENT, ABSENT)));

    assertThat(pools.of(SHIP).unreadable())
        .containsExactly("resourceNetworkPowerPools.itemPools.0.sourceType");
  }

  @NotNull
  private static JsonNode network(@NotNull String maxDefault, @NotNull String... slots) {
    return component(
        SHIP,
        3,
        "resourceNetworkPowerPools",
        cell(
            object(
                "maxDefaultDistribution",
                maxDefault,
                "itemPools",
                cell("[" + String.join(",", slots) + "]"))));
  }

  @NotNull
  private static String pool(
      @NotNull String kind, @NotNull String poolSize, @NotNull String maxItemCount) {
    return cell(
        object(
            "sourceType",
            text(kind),
            "itemType",
            text("WeaponGun"),
            "poolSize",
            poolSize,
            "maxItemCount",
            maxItemCount));
  }
}
