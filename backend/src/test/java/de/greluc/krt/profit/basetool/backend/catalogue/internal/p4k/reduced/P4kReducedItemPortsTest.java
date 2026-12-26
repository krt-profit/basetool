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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPorts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The port definitions of each item from {@code configurations.itemPorts} (REQ-P4K-112). */
class P4kReducedItemPortsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The item the fixture row belongs to. */
  private static final String ITEM = "6c7e0e1a-5b1f-4d3a-9f0e-2a1b3c4d5e6f";

  /** The record index of that item. */
  private static final long RECORD = 7;

  /** The first port of the fixture, its display name of an encrypted id. */
  private static final P4kItemPort WEAPON =
      new P4kItemPort(
          1,
          0,
          "hardpoint_weapon",
          new P4kLocalisedText("@item_port_weapon", "Weapon", "Waffe", P4kValueOrigin.ENCRYPTED),
          1,
          3,
          List.of(
              new P4kPortTypeDto("WeaponGun", List.of("Gun", "Rocket")),
              new P4kPortTypeDto("Missile", List.of())),
          List.of("uneditable", "invisible"),
          List.of("$tagA", "tagB"),
          List.of(),
          P4kValueOrigin.ENCRYPTED);

  /** The second port of the fixture: the same name, no display name, no upper size limit. */
  private static final P4kItemPort TURRET =
      new P4kItemPort(
          1,
          1,
          "hardpoint_weapon",
          null,
          2,
          null,
          List.of(new P4kPortTypeDto("Turret", List.of())),
          List.of(),
          List.of(),
          List.of("$compatible"),
          P4kValueOrigin.UNENCRYPTED);

  private final P4kReducedItemPorts ports = new P4kReducedItemPorts();
  private final P4kReducedTexts texts = new P4kReducedTexts();

  @BeforeEach
  void readTexts() {
    texts.accept(
        json(
            "{'id':"
                + cell("'name:12:@item_port_weapon'")
                + ",'key':"
                + cell("'@item_port_weapon'")
                + ",'translations':"
                + cell(
                    "{'en':{'displayText':"
                        + cell("'Weapon'")
                        + "},'de':{'displayText':"
                        + cell("'Waffe'")
                        + "}}")
                + "}"));
  }

  @Test
  void aRow_yieldsItsPortsInOrder_repeatedNamesKept_flagsWithoutDollar_tagsAsSpelled()
      throws IOException {
    ports.accept(fixture());

    assertThat(ports.ports(ITEM, RECORD, texts))
        .isEqualTo(new P4kItemPorts(List.of(WEAPON, TURRET), Set.of()));
  }

  @Test
  void anOwnerOfAnotherRecordIndex_orWithoutRows_hasNoPorts() throws IOException {
    ports.accept(fixture());

    assertThat(ports.ports(ITEM, RECORD + 1, texts)).isNull();
    assertThat(ports.ports("00000000-0000-0000-0000-000000000001", RECORD, texts)).isNull();
  }

  @Test
  void anItemWithoutARecordIndex_hasAnUnknownReading() throws IOException {
    ports.accept(fixture());

    assertThat(ports.ports(ITEM, null, texts))
        .isEqualTo(new P4kItemPorts(List.of(), Set.of("recordIndex")));
  }

  @Test
  void aPortWithAnUnreadableValue_keepsItsIndex_withWhatCouldBeRead() throws IOException {
    ObjectNode row = fixture();
    restrictions(row, 0).set("minSize", json(cell("{'sourceText':'big'}")));
    ports.accept(row);

    assertThat(ports.ports(ITEM, RECORD, texts).ports())
        .extracting(P4kItemPort::ordinal, P4kItemPort::minSize, P4kItemPort::maxSize)
        .containsExactly(tuple(0, null, 3), tuple(1, TURRET.minSize(), TURRET.maxSize()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"name", "portOrdinal"})
  void aPortWithoutACertainPlace_leavesNoIndexToCorrect(String field) throws IOException {
    ObjectNode row = fixture();
    port(row, 0).remove(field);
    ports.accept(row);

    assertThat(ports.ports(ITEM, RECORD, texts).ports()).isEmpty();
  }

  @Test
  void rowsOfSeveralContainers_join_orderedByContainerThenOrdinal() throws IOException {
    ObjectNode other = fixture();
    other.set("componentOrdinal", json(cell("0")));
    ports.accept(fixture());
    ports.accept(other);

    P4kItemPorts read = ports.ports(ITEM, RECORD, texts);

    assertThat(read).isNotNull();
    assertThat(read.unreadable()).isEmpty();
    assertThat(read.ports())
        .extracting(P4kItemPort::container, P4kItemPort::ordinal)
        .containsExactly(tuple(0, 0), tuple(0, 1), tuple(1, 0), tuple(1, 1));
  }

  @Test
  void aRepeatedContainerAndOrdinal_makesTheReadingUnknown() throws IOException {
    ports.accept(fixture());
    ports.accept(fixture());

    assertThat(ports.ports(ITEM, RECORD, texts).unreadable()).containsExactly("portOrdinal");
  }

  @Test
  void aContainerWithoutPorts_yieldsAKnownEmptyReading() throws IOException {
    ObjectNode row = fixture();
    row.set("ports", json("{'state':'absent','value':null,'containsEncryptedSource':false}"));
    ports.accept(row);

    assertThat(ports.ports(ITEM, RECORD, texts)).isEqualTo(new P4kItemPorts(List.of(), Set.of()));
  }

  @Test
  void anEncryptedCell_makesItsPortEncrypted() throws IOException {
    ObjectNode row = fixture();
    restrictions(row, 1).set("maxSize", json(encryptedCell("{'type':'int32','value':4}")));
    ports.accept(row);

    P4kItemPort turret = ports.ports(ITEM, RECORD, texts).ports().get(1);

    assertThat(turret.maxSize()).isEqualTo(4);
    assertThat(turret.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aDisplayNameTheTablesLack_makesTheReadingUnknown_andKeepsThePortsPlaces()
      throws IOException {
    ObjectNode row = fixture();
    port(row, 1).set("displayName", json(cell("'name:99:@unknown'")));
    ports.accept(row);

    P4kItemPorts read = ports.ports(ITEM, RECORD, texts);

    assertThat(read.unreadable()).containsExactly("displayName");
    assertThat(read.ports()).hasSize(2);
    assertThat(read.ports().get(1).displayName()).isNull();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("unreadableValues")
  void anUnreadableValue_makesTheItemsReadingUnknown(
      String field, String replacement, String reason) throws IOException {
    ObjectNode row = fixture();
    if ("name".equals(field) || "portOrdinal".equals(field)) {
      port(row, 0).remove(field);
    } else if ("type".equals(field) || "subTypes".equals(field)) {
      ((ObjectNode) restrictions(row, 0).at("/types/value/0/value")).set(field, json(replacement));
    } else if ("componentOrdinal".equals(field)) {
      row.remove(field);
    } else {
      restrictions(row, 0).set(field, json(replacement));
    }
    ports.accept(row);

    P4kItemPorts read = ports.ports(ITEM, RECORD, texts);

    assertThat(read).isNotNull();
    assertThat(read.unreadable()).containsExactly(reason);
    assertThat(read.isKnown()).isFalse();
  }

  /**
   * The values the import cannot read, each with the field it replaces and the reason it reports.
   *
   * @return the field, the replacing JSON and the reported reason
   */
  static Stream<Arguments> unreadableValues() {
    return Stream.of(
        Arguments.of("minSize", cell("{'sourceText':'big'}"), "minSize"),
        Arguments.of("maxSize", cell("true"), "maxSize"),
        Arguments.of("maxSize", cell("{'type':'int32','value':-1}"), "maxSize"),
        Arguments.of("maxSize", cell("2.5"), "maxSize"),
        Arguments.of("type", cell("false"), "types"),
        Arguments.of("type", cell("'0f0e0d0c-0b0a-0908-0706-050403020100'"), "types"),
        Arguments.of("subTypes", cell("[" + cell("3") + "]"), "types"),
        Arguments.of("flags", cell("7"), "flags"),
        Arguments.of("portTags", "{'unexpected':true}", "portTags"),
        Arguments.of("name", "", "name"),
        Arguments.of("portOrdinal", "", "portOrdinal"),
        Arguments.of("componentOrdinal", "", "componentOrdinal"));
  }

  /**
   * Reads the fixture row afresh, so a test can change it.
   *
   * @return the row
   * @throws IOException when the fixture cannot be read
   */
  @NotNull
  private static ObjectNode fixture() throws IOException {
    try (InputStream in =
        P4kReducedItemPortsTest.class.getResourceAsStream("/p4k/item-ports-row.json")) {
      return (ObjectNode) MAPPER.readTree(Objects.requireNonNull(in, "item-ports-row.json"));
    }
  }

  /**
   * Returns one port object of a row.
   *
   * @param row the row
   * @param index the port's place in the row
   * @return the port object
   */
  @NotNull
  private static ObjectNode port(@NotNull JsonNode row, int index) {
    return (ObjectNode) row.at("/ports/value/" + index + "/value");
  }

  /**
   * Returns the restrictions of one port of a row.
   *
   * @param row the row
   * @param index the port's place in the row
   * @return the restrictions object
   */
  @NotNull
  private static ObjectNode restrictions(@NotNull JsonNode row, int index) {
    return (ObjectNode) port(row, index).get("restrictions");
  }

  /**
   * Wraps a JSON value in an unencrypted present cell.
   *
   * @param value the value, JSON with single quotes
   * @return the cell
   */
  @NotNull
  private static String cell(@NotNull String value) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':false}";
  }

  /**
   * Wraps a JSON value in an encrypted present cell.
   *
   * @param value the value, JSON with single quotes
   * @return the cell
   */
  @NotNull
  private static String encryptedCell(@NotNull String value) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':true}";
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
