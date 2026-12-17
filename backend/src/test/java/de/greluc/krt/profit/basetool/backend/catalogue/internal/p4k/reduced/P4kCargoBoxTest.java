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
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The extents of a cargo box and how two boxes compare (REQ-P4K-104). */
class P4kCargoBoxTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Test
  void aVectorCell_isReadSmallestExtentFirst() {
    JsonNode cell =
        json(
            "{'state':'present','containsEncryptedSource':false,'value':{"
                + "'x':{'state':'present','containsEncryptedSource':false,"
                + "'value':{'type':'f32','finite':6.25}},"
                + "'y':{'state':'present','containsEncryptedSource':false,'value':10},"
                + "'z':{'state':'present','containsEncryptedSource':false,'value':'3.75'}}}");

    assertThat(P4kCargoBox.read(cell)).isEqualTo(new P4kCargoBox(3.75, 6.25, 10));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'x':1,'y':1}",
        "{'x':1,'y':1,'z':-1}",
        "{'x':1,'y':1,'z':{'state':'unreadable','value':null,'containsEncryptedSource':null}}",
        "null"
      })
  void aVectorWithoutThreeNonNegativeExtents_isNoBox(@NotNull String vector) {
    assertThat(P4kCargoBox.read(json(vector))).isNull();
  }

  @Test
  void aBox_fitsWithinAnotherInAnyOrientation_withinTheTolerance() {
    P4kCargoBox container = new P4kCargoBox(2.5, 2.5, 10);

    assertThat(container.fitsWithin(new P4kCargoBox(2.5, 2.5, 10))).isTrue();
    assertThat(container.fitsWithin(new P4kCargoBox(2.4995, 3.75, 10.0005))).isTrue();
    assertThat(container.fitsWithin(new P4kCargoBox(2.5, 6.25, 9.9))).isFalse();
    assertThat(container.fitsWithin(new P4kCargoBox(2.49, 5, 20))).isFalse();
  }

  @Test
  void extentsOutOfOrder_areRefused() {
    assertThatIllegalArgumentException().isThrownBy(() -> new P4kCargoBox(2.5, 1.25, 10));
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}
