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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The freight containers, picked from the space the cargo items take (REQ-P4K-104). */
class P4kReducedCargoShapesTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The occupancy dimensions of a 32 SCU container, readable. */
  private static final String LONG_BOX = vector("2.5", "10", "2.5");

  /** The occupancy dimensions of a 1 SCU container, readable. */
  private static final String CUBE = vector("1.25", "1.25", "1.25");

  /** The occupancy dimensions of a 2 SCU container, readable. */
  private static final String DOUBLE_CUBE = vector("1.25", "2.5", "1.25");

  private final P4kReducedItems items = new P4kReducedItems();

  @Test
  void aCargoItemsOccupancy_isReadAsItsShape() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("32", false), LONG_BOX));

    assertThat(shapes())
        .containsExactly(
            Map.entry(
                new P4kCargoShape(32, new P4kCargoBox(2.5, 2.5, 10)), P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aVolumeInHundredthsOfAnScu_isConvertedToScu() {
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition(
            "a",
            cell("{'kind':'centiCargoUnit','centiSCU':" + cell("3200", false) + "}", false),
            LONG_BOX));

    assertThat(shapes().keySet()).extracting(P4kCargoShape::scu).containsExactly(32.0);
  }

  @Test
  void oneShapeStatedTwice_isOneShape_readableWhenEitherStatementIs() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("32", true), LONG_BOX));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", standard("32", false), LONG_BOX));

    assertThat(shapes()).containsOnlyKeys(new P4kCargoShape(32, new P4kCargoBox(2.5, 2.5, 10)));
    assertThat(shapes()).containsValue(P4kValueOrigin.UNENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{'state':'unreadable','value':null}", "5", "{'kind':'krt'}"})
  void aSpaceOneItemStatesInAnotherForm_leavesEveryShapeUnread(@NotNull String wrong) {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("2", false), DOUBLE_CUBE));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", wrong, CUBE));

    assertThat(items.containerShapes()).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void anItemWithoutAPositiveVolumeAndReadableDimensions_hasNoShape() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("0", false), LONG_BOX));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", standard("32", false), "null"));
    items.accept(
        P4kReducedItems.DEFINITIONS, definition("c", cell("{'kind':'base'}", false), LONG_BOX));
    items.accept(
        P4kReducedItems.DEFINITIONS,
        json("{'guid':" + cell("'d'", false) + ",'components':" + cell("[]", false) + "}"));

    assertThat(shapes()).isEmpty();
  }

  @Test
  void aVolumeOfNoWholeScu_isNoContainer() {
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition("box", standard("2.207166", false), vector("1.302", "1.302", "1.302")));
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition("eighth", standard("0.125", false), vector("0.15", "0.15", "0.15")));
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition(
            "prop",
            cell("{'kind':'microCargoUnit','microSCU':" + cell("1", false) + "}", false),
            vector("0.15", "0.15", "0.15")));

    assertThat(shapes()).isEmpty();
  }

  @Test
  void eachSize_takesTheShapeMostItemsOfItsVolumeState() {
    items.accept(P4kReducedItems.DEFINITIONS, definition("a", standard("2", false), DOUBLE_CUBE));
    items.accept(P4kReducedItems.DEFINITIONS, definition("b", standard("2", false), DOUBLE_CUBE));
    items.accept(P4kReducedItems.DEFINITIONS, definition("c", standard("2", false), CUBE));
    items.accept(P4kReducedItems.DEFINITIONS, definition("d", standard("1", false), CUBE));

    assertThat(shapes())
        .containsOnlyKeys(
            new P4kCargoShape(1, new P4kCargoBox(1.25, 1.25, 1.25)),
            new P4kCargoShape(2, new P4kCargoBox(1.25, 1.25, 2.5)));
  }

  @Test
  void aTieBetweenShapesOfOneVolume_goesToTheShorterBox() {
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition("a", standard("4", false), vector("2.5", "2.5", "1.25")));
    items.accept(
        P4kReducedItems.DEFINITIONS,
        definition("b", standard("4", false), vector("0.65", "2", "2.5")));

    assertThat(shapes()).containsOnlyKeys(new P4kCargoShape(4, new P4kCargoBox(0.65, 2, 2.5)));
  }

  /** The shapes the items make, none for the absent value. */
  @NotNull
  private Map<P4kCargoShape, P4kValueOrigin> shapes() {
    P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> shapes = items.containerShapes();
    assertThat(shapes.keepsStored()).isFalse();
    return Objects.requireNonNullElse(shapes.value(), Map.of());
  }

  /**
   * Writes an item definition whose attachment states an occupancy.
   *
   * @param guid the item's GUID
   * @param volume the volume cell's JSON, with single quotes
   * @param dimensions the dimension cell's JSON
   * @return the row
   */
  @NotNull
  private static JsonNode definition(
      @NotNull String guid, @NotNull String volume, @NotNull String dimensions) {
    String attachment =
        "{'kind':'attachment','value':"
            + cell(
                "{'inventoryOccupancyVolume':"
                    + volume
                    + ",'inventoryOccupancyDimensions':"
                    + dimensions
                    + "}",
                false)
            + "}";
    return json(
        "{'guid':"
            + cell("'" + guid + "'", false)
            + ",'components':"
            + cell("[" + attachment + "]", false)
            + "}");
  }

  /**
   * Writes a volume in SCU.
   *
   * @param amount the amount's JSON
   * @param encrypted whether the amount's cell has an encrypted source
   * @return the volume cell's JSON, with single quotes
   */
  @NotNull
  private static String standard(@NotNull String amount, boolean encrypted) {
    return cell(
        "{'kind':'standardCargoUnit','sourceType':"
            + cell("'SStandardCargoUnit'", false)
            + ",'standardCargoUnits':"
            + cell(amount, encrypted)
            + "}",
        false);
  }

  /**
   * Writes a vector cell.
   *
   * @param x the x extent's JSON
   * @param y the y extent's JSON
   * @param z the z extent's JSON
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String vector(@NotNull String x, @NotNull String y, @NotNull String z) {
    return cell(
        "{'x':" + cell(x, false) + ",'y':" + cell(y, false) + ",'z':" + cell(z, false) + "}",
        false);
  }

  /**
   * Wraps a value in a present sourced cell.
   *
   * @param value the value's JSON, with single quotes
   * @param encrypted whether the cell has an encrypted source
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String cell(@NotNull String value, boolean encrypted) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':" + encrypted + "}";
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
