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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

/** The test cells are written field by field, each a name followed by its JSON. */
class P4kCellsTest {

  @Test
  void anObject_holdsItsFieldsInOrder() {
    assertThat(P4kCells.object()).isEqualTo("{}");
    assertThat(P4kCells.object("a", "1", "b", "true")).isEqualTo("{\"a\":1,\"b\":true}");
  }

  @Test
  void aFieldWithoutItsJson_isRefusedByName() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> P4kCells.object("a", "1", "b"))
        .withMessageContaining("b");
  }
}
