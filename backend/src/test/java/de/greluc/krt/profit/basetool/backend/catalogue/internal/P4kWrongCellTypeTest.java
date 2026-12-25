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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellSpecimen.Cell;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellSpecimen.Fault;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** A cell whose value has a type no field of the catalogue has never stops the reader. */
class P4kWrongCellTypeTest {

  @Test
  void aCellOfAWrongType_isNoReasonToRefuseTheCatalogue() {
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    List<Cell> cells = specimen.cells(Fault.WRONG_TYPE);
    ObjectNode root = P4kTestCatalogues.tree();
    final int fixtureItems = read(root).items().size();
    for (int place = 0; place < cells.size(); place++) {
      specimen.addTo(
          root,
          UUID.randomUUID(),
          P4kCellSpecimen.FIRST_RECORD + (long) place * P4kCellSpecimen.RECORDS,
          List.of(cells.get(place)));
    }

    assertThat(read(root).items()).hasSizeGreaterThan(fixtureItems);
  }

  private static P4kCatalogue read(ObjectNode root) {
    return P4kTestCatalogues.reader()
        .read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }
}
