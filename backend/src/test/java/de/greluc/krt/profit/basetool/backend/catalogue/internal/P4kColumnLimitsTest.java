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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import org.junit.jupiter.api.Test;

/** A column's mapping tells what it holds, and a value beyond that counts as unreadable. */
class P4kColumnLimitsTest {

  @Test
  void aText_isHeldUpToTheLengthOfItsColumn() {
    P4kColumnLimits shop = P4kColumnLimits.of(P4kKind.SHOP);

    assertThat(shop.holds("star_system", "x".repeat(64))).isTrue();
    assertThat(shop.holds("star_system", "\uD83D\uDE80".repeat(64))).isTrue();
    assertThat(shop.holds("star_system", "x".repeat(65))).isFalse();
    assertThat(shop.holds("entity_name", "x".repeat(255))).isTrue();
    assertThat(shop.holds("entity_name", "x".repeat(256))).isFalse();
    assertThat(shop.holds("shop_key", "x".repeat(9000))).isTrue();
    assertThat(shop.holds("star_system", null)).isTrue();
  }

  @Test
  void anInheritedColumnWithoutAName_isHeldAsWell() {
    P4kColumnLimits port = P4kColumnLimits.of(ShipTypeLoadoutPort.class);

    assertThat(port.holds("name", "x".repeat(256))).isFalse();
    assertThat(port.holds("display_name_key", "x".repeat(256))).isFalse();
  }

  @Test
  void aNumber_isHeldWithinThePrecisionOfItsColumn() {
    P4kColumnLimits ship = P4kColumnLimits.of(ShipType.class);

    assertThat(ship.holds("scu", 9_999_999.999)).isTrue();
    assertThat(ship.holds("scu", 9_999_999.9996)).isFalse();
    assertThat(ship.holds("scu", -1e30)).isFalse();
  }

  @Test
  void aValueItsColumnDoesNotHold_isUnreadable() {
    P4kColumnLimits shop = P4kColumnLimits.of(P4kKind.SHOP);
    P4kSourced<String> brand = new P4kSourced<>("x".repeat(65), P4kValueOrigin.UNENCRYPTED);

    assertThat(shop.fit("brand", brand).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(shop.fit("entity_name", brand)).isSameAs(brand);
  }
}
