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
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.encrypted;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A jump point takes the ship size of the configurations its gate entities operate. */
class P4kReducedJumpPointsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String GATE = "00000000-0000-4000-8000-000000004185";
  private static final String OWNER = "00000000-0000-4000-8000-000000004186";
  private static final String OTHER = "00000000-0000-4000-8000-000000004187";

  private final P4kReducedJumpPoints jumpPoints = new P4kReducedJumpPoints();

  @Test
  void aGate_takesTheSizeOfItsConfiguration_byOwnerAndOrdinal() {
    acceptConfiguration(7, 0, text("XL"));
    acceptConfiguration(7, 1, text("S"));
    acceptGate(cell("false"), 0);

    assertThat(jumpPoints.largestShipSize(GATE))
        .isEqualTo(new P4kSourced<>("XL", P4kValueOrigin.UNENCRYPTED));
    assertThat(jumpPoints.largestShipSize("other")).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
    assertThat(jumpPoints.largestShipSize(null)).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @Test
  void anEncryptedPartOfTheJoin_makesTheSizeEncrypted() {
    acceptConfiguration(7, 0, text("M"));
    acceptGate(encrypted("true"), 0);

    assertThat(jumpPoints.largestShipSize(GATE))
        .isEqualTo(new P4kSourced<>("M", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aGateWithAConfigurationWithoutASize_isNotReadCompletely() {
    acceptConfiguration(7, 0, text("XL"));
    acceptConfiguration(7, 1, ABSENT);
    acceptGate(cell("true"), 0, 1);

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void aGateWithAConfigurationTheCatalogueDoesNotList_isNotReadCompletely() {
    acceptConfiguration(7, 0, text("XL"));
    acceptGate(cell("true"), 0, 3);

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void aGateWithAnUnreadablePart_isNotReadCompletely() {
    acceptConfiguration(7, 0, text("XL"));
    acceptGate(P4kCells.withState("unreadable").toString(), 0);

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "[5]", "[null]", "{\"unexpected\":true}"})
  void aGateWithEntitiesOfAnotherForm_isNotReadCompletely(@NotNull String entities) {
    acceptConfiguration(7, 0, text("XL"));
    jumpPoints.accept(
        "placements.jumpEndpoints",
        read(object("starmapRecordGuid", text(GATE), "gate", object("entities", entities))));

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void anAbsentGate_tellsNothing() {
    jumpPoints.accept(
        "placements.jumpEndpoints", read(object("starmapRecordGuid", text(GATE), "gate", ABSENT)));

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @Test
  void aConfigurationOfAnotherOwnerAtTheSameIndex_isNotTheGates() {
    acceptConfiguration(OTHER, 7, 0, text("S"));
    acceptConfiguration(7, 0, text("XL"));
    acceptGate(cell("true"), 0);

    assertThat(jumpPoints.largestShipSize(GATE))
        .isEqualTo(new P4kSourced<>("XL", P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void configurationsThatDisagree_stateNoSize() {
    acceptConfiguration(7, 0, text("XL"));
    acceptConfiguration(7, 1, text("S"));
    acceptGate(cell("true"), 0, 1);

    assertThat(jumpPoints.largestShipSize(GATE)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  private void acceptConfiguration(int index, int ordinal, @NotNull String size) {
    acceptConfiguration(OWNER, index, ordinal, size);
  }

  private void acceptConfiguration(
      @NotNull String owner, int index, int ordinal, @NotNull String size) {
    jumpPoints.accept(
        "configurations.jumpPointConfigurations",
        read(
            object(
                "ownerGuid",
                text(owner),
                "ownerRecordIndex",
                cell(String.valueOf(index)),
                "componentOrdinal",
                cell(String.valueOf(ordinal)),
                "largestShipSizeCode",
                size)));
  }

  private void acceptGate(@NotNull String marker, @NotNull int... ordinals) {
    StringBuilder references = new StringBuilder();
    for (int ordinal : ordinals) {
      references
          .append(references.isEmpty() ? "" : ",")
          .append("{\"ownerRecordIndex\":7,\"componentOrdinal\":")
          .append(ordinal)
          .append('}');
    }
    jumpPoints.accept(
        "placements.jumpEndpoints",
        read(
            object(
                "starmapRecordGuid",
                text(GATE),
                "gate",
                cell(
                    object(
                        "marker",
                        marker,
                        "entities",
                        "[{\"operatingEntity\":"
                            + cell(object("ownerGuid", text(OWNER)))
                            + ",\"operatingConfigurations\":"
                            + cell("[" + references + "]")
                            + "}]")))));
  }

  @NotNull
  private static JsonNode read(@NotNull String json) {
    return MAPPER.readTree(json);
  }
}
