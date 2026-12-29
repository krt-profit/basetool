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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.IntNode;

/** Where a correction of an item's declared ports sits in a row (REQ-CATX-015). */
class ExchangeCatalogItemPortPlacementTest {

  private static final CatalogueItemPortFacts GUN =
      port(0, 0, "hardpoint_weapon", P4kValueOrigin.ENCRYPTED);
  private static final CatalogueItemPortFacts MISSILE =
      port(0, 1, "hardpoint_missile", P4kValueOrigin.UNENCRYPTED);
  private static final CatalogueItemPortFacts SECOND_GUN =
      port(1, 0, "hardpoint_weapon", P4kValueOrigin.UNENCRYPTED);
  private static final List<CatalogueItemPortFacts> DECLARED = List.of(GUN, MISSILE, SECOND_GUN);

  private final ExchangeCatalogItemPortPlacement member =
      new ExchangeCatalogItemPortPlacement(DECLARED, DECLARED, true);
  private final ExchangeCatalogItemPortPlacement publicRow =
      new ExchangeCatalogItemPortPlacement(DECLARED, List.of(MISSILE, SECOND_GUN), false);

  @Test
  void aPortAddressedByPositionPointsAtItsFieldInTheRow() {
    assertThat(member.pointer(correction("ports.ports[1].maxSize", null)))
        .isEqualTo("/ports/1/maxSize");
    assertThat(publicRow.pointer(correction("ports.ports[1].maxSize", null)))
        .isEqualTo("/ports/0/maxSize");
  }

  @Test
  void aPortAddressedByAUniqueComponentValuePointsAtItsField() {
    assertThat(member.pointer(correction("ports.ports[name=hardpoint_missile].minSize", null)))
        .isEqualTo("/ports/1/minSize");
    assertThat(publicRow.pointer(correction("ports.ports[container=1].name", null)))
        .isEqualTo("/ports/1/name");
  }

  @Test
  void aSelectorMatchingSeveralPortsOrNoneIsNotPlaced() {
    assertThat(member.pointer(correction("ports.ports[name=hardpoint_weapon].minSize", null)))
        .isNull();
    assertThat(member.pointer(correction("ports.ports[name=hardpoint_none].minSize", null)))
        .isNull();
    assertThat(member.pointer(correction("ports.ports[7].minSize", null))).isNull();
  }

  @Test
  void anEntryOfAPortsTagListPointsAtTheListAndKeepsItsIndex() {
    assertThat(member.pointer(correction("ports.ports[2].requiredTags", 0)))
        .isEqualTo("/ports/2/requiredTags");
    assertThat(member.pointer(correction("ports.ports[2].portTags", 1)))
        .isEqualTo("/ports/2/portTags");
    assertThat(member.pointer(correction("ports.ports[2].requiredTags", null))).isNull();
  }

  @Test
  void flagsArePlacedOnlyWhereTheVariantDeliversThem() {
    assertThat(member.pointer(correction("ports.ports[2].flags", 0))).isEqualTo("/ports/2/flags");
    assertThat(publicRow.pointer(correction("ports.ports[2].flags", 0))).isNull();
  }

  @Test
  void aPortThePublicRowWithholdsIsNotPlacedThere() {
    assertThat(publicRow.pointer(correction("ports.ports[0].maxSize", null))).isNull();
  }

  @Test
  void typesDisplayNamesAndOtherPathsAreNotPlaced() {
    assertThat(member.pointer(correction("ports.ports[0].types[0].type", null))).isNull();
    assertThat(member.pointer(correction("ports.ports[0].displayName.en", null))).isNull();
    assertThat(member.pointer(correction("ports.ports[0].types", 0))).isNull();
    assertThat(member.pointer(correction("type", null))).isNull();
  }

  private static CatalogueCorrection correction(String path, Integer index) {
    return new CatalogueCorrection(
        path,
        path,
        index,
        IntNode.valueOf(3),
        Instant.parse("2026-12-10T08:00:00Z"),
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Grund.",
        "Reason.",
        null,
        null);
  }

  private static CatalogueItemPortFacts port(
      int container, int ordinal, String name, P4kValueOrigin origin) {
    return new CatalogueItemPortFacts(
        container,
        ordinal,
        name,
        1,
        3,
        List.of("WeaponGun.Gun"),
        List.of("uneditable"),
        List.of("$tagA"),
        List.of("$compatible"),
        null,
        origin);
  }
}
