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

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The value shapes of the reduced catalogue (REQ-P4K-003). */
class P4kReducedCellsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** A record GUID the links point at. */
  private static final String GUID = "00ab31a0-7de2-44f7-a567-7ff88fdbad49";

  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }

  @NotNull
  private static String cell(@NotNull String value, boolean encrypted) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':" + encrypted + "}";
  }

  @Test
  void aPresentCell_yieldsItsValue_andNestedCellsUnwrap() {
    assertThat(P4kReducedCells.text(json(cell("'Bengal'", false)))).isEqualTo("Bengal");
    assertThat(P4kReducedCells.number(json(cell(cell("2.5", false), false)))).isEqualTo(2.5);
  }

  @Test
  void anAbsentCell_yieldsNoValue() {
    JsonNode absent = json("{'state':'absent','containsEncryptedSource':false}");

    assertThat(P4kReducedCells.value(absent).isMissingNode()).isTrue();
    assertThat(P4kReducedCells.text(absent)).isNull();
    assertThat(P4kReducedCells.number(absent)).isNull();
    assertThat(P4kReducedCells.list(absent)).isEmpty();
    assertThat(P4kReducedCells.texts(absent)).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"absent", "null", "unreadable", "unsupported", "invalid"})
  void aCellWhoseStateIsNotPresent_yieldsNoValue_evenWhenItHoldsOne(String state) {
    JsonNode cell = json("{'state':'" + state + "','value':-1,'containsEncryptedSource':false}");

    assertThat(P4kReducedCells.value(cell).isMissingNode()).isTrue();
    assertThat(P4kReducedCells.number(cell)).isNull();
    assertThat(P4kReducedCells.number(json(cell(cell.toString(), false)))).isNull();
  }

  @Test
  void onlyACellFlaggedSo_isEncrypted() {
    assertThat(P4kReducedCells.encrypted(json(cell("1", true)))).isTrue();
    assertThat(P4kReducedCells.encrypted(json(cell("1", false)))).isFalse();
    assertThat(P4kReducedCells.encrypted(json("{'value':1,'containsEncryptedSource':true}")))
        .isFalse();
    assertThat(P4kReducedCells.encrypted(null)).isFalse();
  }

  @Test
  void aNumber_isReadFromEveryShapeTheCatalogueWrites() {
    assertThat(P4kReducedCells.number(json("12.25"))).isEqualTo(12.25);
    assertThat(P4kReducedCells.number(json("'-1.5e3'"))).isEqualTo(-1500.0);
    assertThat(P4kReducedCells.number(json("{'type':'f32','value':0.5}"))).isEqualTo(0.5);
    assertThat(P4kReducedCells.number(json("{'type':'f32','finite':3}"))).isEqualTo(3.0);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'type':'f32','finite':null}",
        "'NaN'",
        "'12 m'",
        "'1e400'",
        "1e400",
        "{'type':'f64','value':'-1e400'}",
        "true",
        "[1]"
      })
  void aNonFiniteOrNonNumericValue_isNoNumber(String value) {
    assertThat(P4kReducedCells.number(json(value))).isNull();
  }

  @Test
  void aWholeNumber_acceptsIntegralValuesOnly() {
    assertThat(P4kReducedCells.whole(json("88196"))).isEqualTo(88_196L);
    assertThat(P4kReducedCells.whole(json("3.0"))).isEqualTo(3L);
    assertThat(P4kReducedCells.whole(json("3.5"))).isNull();
    assertThat(P4kReducedCells.whole(json("1e30"))).isNull();
    assertThat(P4kReducedCells.integer(json("4294967296"))).isNull();
    assertThat(P4kReducedCells.integer(json("'7'"))).isEqualTo(7);
  }

  @Test
  void aLink_yieldsTheGuidOfAPresentTargetOnly() {
    assertThat(P4kReducedCells.link(json("'" + GUID + "'"))).isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'guid':'" + GUID + "','status':'present'}")))
        .isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'guid':'" + GUID + "','status':'dangling'}"))).isNull();
    assertThat(P4kReducedCells.link(json("{'kind':'record','value':{'guid':'" + GUID + "'}}")))
        .isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'kind':'tag','value':'" + GUID + "'}"))).isNull();
    assertThat(P4kReducedCells.link(json("17"))).isNull();
  }

  @Test
  void aListOfLinks_keepsItsOrder_andReadsADanglingLinkAsNull() {
    JsonNode links =
        json(
            "["
                + cell("'" + GUID + "'", false)
                + ",{'guid':'x','status':'dangling'},{'kind':'record','value':'y'}]");

    assertThat(P4kReducedCells.links(links)).containsExactly(GUID, null, "y");
    assertThat(P4kReducedCells.links(json("'" + GUID + "'"))).isNull();
  }

  @Test
  void aListOfTexts_readsANonTextElementAsNull() {
    assertThat(P4kReducedCells.texts(json("['editable',3," + cell("'uneditable'", false) + "]")))
        .containsExactlyElementsOf(Arrays.asList("editable", null, "uneditable"));
  }
}
