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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Reads the cargo facts of a ship, whose readable parts never hide an unreadable one. */
class P4kReducedShipCargoTest {

  private static final String SHIP = "0f000000-0000-4000-8000-0000000fb001";

  private static final String ROW =
      """
      {'shipGuid': '%s', 'shipRecordIndex': 7, 'cargo': {
        'scu': {'state': 'present', 'value': 14, 'containsEncryptedSource': false},
        'scuComplete': true,
        'unresolvedLoadout': false,
        'freight': {'scu': 12, 'complete': true, 'containsEncryptedSource': false},
        'crafting': {'scu': 2, 'complete': true, 'containsEncryptedSource': false},
        'mining': {'scu': null, 'complete': false, 'containsEncryptedSource': false},
        'mounts': [
          {'position': {'loadoutRecordIndex': 3, 'portOrdinals': [1, 0]}, 'purpose': 'freight'},
          {'position': {'loadoutRecordIndex': 3, 'portOrdinals': [2]}, 'purpose': 'crafting'}]}}
      """
          .formatted(SHIP)
          .replace('\'', '"');

  private final ObjectNode row = (ObjectNode) json(ROW);
  private final P4kReducedShipCargo cargo = new P4kReducedShipCargo();

  @Test
  void aReadableCargo_isTold_withItsFreightGridsAlone() {
    cargo.accept(row);

    P4kShipCargo read = cargo.of(SHIP);
    assertThat(cargo.freight(SHIP)).isEqualTo(P4kSourced.of(12.0, P4kValueOrigin.UNENCRYPTED));
    assertThat(read.freightComplete()).isTrue();
    assertThat(read.installedScu().value()).isEqualTo(14);
    assertThat(read.craftingScu().value()).isEqualTo(2);
    assertThat(read.miningScu().gap()).isEqualTo(P4kGap.UNSTATED);
    assertThat(read.mounts().value()).hasSize(2);
    assertThat(cargo.freightMounts(SHIP).value())
        .singleElement()
        .satisfies(mount -> assertThat(mount.position().port().ordinals()).containsExactly(1, 0));
  }

  @Test
  void aRecordNumberTwoShipsState_leavesTheirFreightGridsOpen_andTheirCapacitiesTold() {
    String other = "0f000000-0000-4000-8000-0000000fb002";
    cargo.accept(row);
    cargo.accept(row.deepCopy().put("shipGuid", other));

    assertThat(cargo.freightMounts(SHIP).gap()).isEqualTo(P4kGap.UNKNOWN);
    assertThat(cargo.freightMounts(other).gap()).isEqualTo(P4kGap.UNKNOWN);
    assertThat(cargo.freight(SHIP).value()).isEqualTo(12);
  }

  @Test
  void aShipStatedTwice_keepsItsFreightGrids() {
    cargo.accept(row);
    cargo.accept(row);

    assertThat(cargo.freightMounts(SHIP).value()).hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({
    "/freight, complete, UNREADABLE",
    "/freight, scu, UNREADABLE",
    "'', freight, UNREADABLE",
    "/freight, -complete, UNKNOWN",
    "'', -freight, UNKNOWN"
  })
  void aFreightThatIsNotTold_staysOpen(
      @NotNull String holder, @NotNull String field, @NotNull P4kGap gap) {
    change(holder, field);

    cargo.accept(row);

    assertThat(cargo.freight(SHIP).gap()).isEqualTo(gap);
    assertThat(cargo.of(SHIP).craftingScu().value()).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource({"scuComplete, UNREADABLE", "scu, UNREADABLE", "-scuComplete, UNKNOWN"})
  void anInstalledTotalThatIsNotTold_staysOpen(@NotNull String field, @NotNull P4kGap gap) {
    change("", field);

    cargo.accept(row);

    assertThat(cargo.of(SHIP).installedScu().gap()).isEqualTo(gap);
  }

  @ParameterizedTest
  @CsvSource({
    "'', mounts, UNREADABLE",
    "/mounts/1, purpose, UNREADABLE",
    "/mounts/0, position, UNREADABLE",
    "/mounts/0/position, portOrdinals, UNREADABLE",
    "'', -mounts, UNKNOWN",
    "/mounts/1, -purpose, UNKNOWN",
    "/mounts/0, -position, UNKNOWN"
  })
  void mountsThatAreNotToldAsAWhole_stayOpen(
      @NotNull String holder, @NotNull String field, @NotNull P4kGap gap) {
    change(holder, field);

    cargo.accept(row);

    assertThat(cargo.of(SHIP).mounts().value()).isNull();
    assertThat(cargo.of(SHIP).mounts().gap()).isEqualTo(gap);
    assertThat(cargo.freightMounts(SHIP).gap()).isEqualTo(gap);
  }

  @Test
  void aMountOfAnUnknownPurpose_leavesTheFreightGridsOpen_andStaysListed() {
    ((ObjectNode) row.at("/cargo/mounts/1")).put("purpose", "ballroom");

    cargo.accept(row);

    assertThat(cargo.of(SHIP).mounts().value()).hasSize(2);
    assertThat(cargo.freightMounts(SHIP).gap()).isEqualTo(P4kGap.UNKNOWN);
  }

  @Test
  void aShipWithoutFacts_tellsNothing() {
    assertThat(cargo.of(SHIP)).isEqualTo(P4kShipCargo.UNSTATED);
    assertThat(cargo.freightMounts(SHIP))
        .isEqualTo(P4kSourced.<List<P4kReducedShipCargo.FreightMount>>missing(P4kGap.UNKNOWN));
  }

  /**
   * Gives a field of the cargo a form nobody can read, or takes it away.
   *
   * @param holder the pointer to its object within the cargo
   * @param field the field, after a dash to take it away
   */
  private void change(@NotNull String holder, @NotNull String field) {
    ObjectNode object = (ObjectNode) row.at("/cargo" + holder);
    if (field.startsWith("-")) {
      object.remove(field.substring(1));
    } else {
      object.set(field, json("scu".equals(field) ? "\"words\"" : "5"));
    }
  }

  @NotNull
  private static JsonNode json(@NotNull String text) {
    return JsonMapper.shared().readTree(text);
  }
}
