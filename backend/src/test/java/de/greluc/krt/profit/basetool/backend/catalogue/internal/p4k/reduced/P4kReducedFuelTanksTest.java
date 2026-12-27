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
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The capacity of each fuel tank from its resource containers (REQ-P4K-100). */
class P4kReducedFuelTanksTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The tank every row belongs to. */
  private static final String TANK = "11111111-2222-3333-4444-555555555555";

  private final P4kReducedFuelTanks tanks = new P4kReducedFuelTanks();

  @Test
  void aCapacityInScu_isReadWithItsOrigin() {
    tanks.accept(row(TANK, standard("{'type':'f32','finite':14.3}", false), false));

    assertThat(tanks.capacity(TANK)).isEqualTo(new P4kSourced<>(14.3, P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void hundredthsAndMillionthsOfAnScu_areConvertedToScu() {
    String micro = "22222222-2222-3333-4444-555555555555";
    tanks.accept(
        row(TANK, "{'kind':'centiCargoUnit','centiSCU':" + cell("250", false) + "}", false));
    tanks.accept(
        row(micro, "{'kind':'microCargoUnit','microSCU':" + cell("1500000", false) + "}", false));

    assertThat(tanks.capacity(TANK).value()).isEqualTo(2.5);
    assertThat(tanks.capacity(micro).value()).isEqualTo(1.5);
  }

  @Test
  void twoContainersOfOneTank_addUp_withTheStricterOrigin() {
    tanks.accept(row(TANK, standard("4", false), false));
    tanks.accept(row(TANK, standard("6", true), false));

    assertThat(tanks.capacity(TANK)).isEqualTo(new P4kSourced<>(10.0, P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void anEncryptedCapacityCell_marksTheCapacityEncrypted() {
    tanks.accept(row(TANK, standard("3", false), true));

    assertThat(tanks.capacity(TANK).origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'kind':'unknownUnit'}",
        "{'kind':'standardCargoUnit','standardCargoUnits':0}",
        "{'kind':'standardCargoUnit','standardCargoUnits':-2}",
        "{'kind':'centiCargoUnit','centiSCU':1.5}",
        "{'standardCargoUnits':5}"
      })
  void aCapacityWithoutAPositiveAmountOfAKnownUnit_leavesTheTanksCapacityUnknown(
      @NotNull String capacity) {
    tanks.accept(row(TANK, standard("5", false), false));
    tanks.accept(row(TANK, capacity, false));

    assertThat(tanks.capacity(TANK)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void aUnitWithoutAnAmount_statesNoCapacity_andARowWithoutOneDoesNotTellIt() {
    tanks.accept(row(TANK, "{'kind':'base'}", false));
    assertThat(tanks.capacity(TANK)).isEqualTo(P4kSourced.absent());

    tanks.accept(json("{'ownerGuid':'" + TANK + "'}"));
    assertThat(tanks.capacity(TANK)).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @Test
  void anUnreadableCapacityCell_leavesTheTanksCapacityUnknown() {
    tanks.accept(
        json(
            "{'ownerGuid':'"
                + TANK
                + "','capacity':{'state':'unreadable','value':null,"
                + "'containsEncryptedSource':false}}"));

    assertThat(tanks.capacity(TANK)).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @Test
  void anItemWithoutContainers_hasNoCapacity_andARowWithoutAnOwnerIsSkipped() {
    tanks.accept(json("{'capacity':" + cell(standard("5", false), false) + "}"));

    assertThat(tanks.capacity(TANK)).isNull();
  }

  /**
   * Writes a container row.
   *
   * @param owner the owner GUID
   * @param capacity the capacity cell's value, with single quotes
   * @param encrypted whether the capacity cell has an encrypted source
   * @return the row
   */
  @NotNull
  private static JsonNode row(@NotNull String owner, @NotNull String capacity, boolean encrypted) {
    return json(
        "{'ownerGuid':'"
            + owner
            + "','ownerRecordIndex':7,'componentOrdinal':0,'capacity':"
            + cell(capacity, encrypted)
            + ",'inclusiveResources':"
            + cell("[]", false)
            + "}");
  }

  /**
   * Writes a capacity in SCU.
   *
   * @param amount the amount's JSON
   * @param encrypted whether the amount's cell has an encrypted source
   * @return the capacity's value, with single quotes
   */
  @NotNull
  private static String standard(@NotNull String amount, boolean encrypted) {
    return "{'sourceType':"
        + cell("'SStandardCargoUnit'", false)
        + ",'kind':'standardCargoUnit','standardCargoUnits':"
        + cell(amount, encrypted)
        + "}";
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
