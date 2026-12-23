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
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.number;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapTravel;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A starmap object states its facts with the origin of the cells they come from. */
class P4kReducedStarmapTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String OBJECT = "00000000-0000-4000-8000-000000004182";
  private static final String TYPE = "00000000-0000-4000-8000-000000004183";

  private final P4kReducedStarmap starmap = new P4kReducedStarmap();

  @Test
  void anObject_statesItsRadii_anExplicitZeroIncluded_andTheRulesOfItsType() {
    acceptType("true", cell("false"));
    acceptObject(
        "quantumTravelData",
        cell(
            object(
                "obstructionRadius",
                number(1009000),
                "arrivalRadius",
                number(1050000),
                "adoptionRadius",
                number(0))),
        "blockTravel",
        cell("true"));

    assertThat(build().travel())
        .isEqualTo(
            new P4kStarmapTravel(
                stated(1009000.0),
                stated(1050000.0),
                stated(0.0),
                stated(true),
                stated(false),
                stated(true)));
  }

  @Test
  void anAbsentOrNonFiniteRadius_andAnObjectWithoutTravelData_stateNone() {
    acceptObject(
        "quantumTravelData",
        cell(
            object(
                "obstructionRadius",
                ABSENT,
                "arrivalRadius",
                cell("{\"type\":\"f32\",\"finite\":null}"),
                "adoptionRadius",
                number(5))));
    acceptObject("quantumTravelData", ABSENT);

    P4kStarmapTravel travel = build().travel();
    assertThat(travel.obstructionRadius()).isEqualTo(P4kSourced.absent());
    assertThat(travel.arrivalRadius()).isEqualTo(P4kSourced.absent());
    assertThat(travel.adoptionRadius()).isEqualTo(stated(5.0));
    assertThat(travel.destination()).isEqualTo(P4kSourced.absent());
    assertThat(objects().getLast().travel())
        .isEqualTo(
            new P4kStarmapTravel(
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.absent()));
  }

  @Test
  void anEncryptedRule_makesOnlyItsOwnFactEncrypted() {
    acceptType("true", encrypted("true"));
    acceptObject("blockTravel", cell("false"));

    P4kStarmapTravel travel = build().travel();
    assertThat(travel.destination().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(travel.ignoredAsObstacle())
        .isEqualTo(new P4kSourced<>(true, P4kValueOrigin.ENCRYPTED));
  }

  private void acceptType(@NotNull String destination, @NotNull String ignored) {
    starmap.accept(
        P4kReducedStarmap.TYPES,
        read(
            object(
                "guid",
                text(TYPE),
                "name",
                text("Planet"),
                "validQuantumTravelDestination",
                cell(destination),
                "ignoreAsRoutingObstacle",
                ignored)));
  }

  /**
   * Hands an object of the type to the part.
   *
   * @param fields the names and cells of its other fields
   */
  private void acceptObject(@NotNull String... fields) {
    String[] all = new String[fields.length + 4];
    all[0] = "guid";
    all[1] = text(OBJECT);
    all[2] = "type";
    all[3] = cell(object("guid", text(TYPE)));
    System.arraycopy(fields, 0, all, 4, fields.length);
    starmap.accept(P4kReducedStarmap.OBJECTS, read(object(all)));
  }

  @NotNull
  private P4kStarmapObjectDto build() {
    return objects().getFirst();
  }

  @NotNull
  private List<P4kStarmapObjectDto> objects() {
    return starmap.build(
        new P4kReducedTexts(), new P4kReducedStorage(), new P4kReducedJumpPoints());
  }

  @NotNull
  private static JsonNode read(@NotNull String json) {
    return MAPPER.readTree(json);
  }

  @NotNull
  private static <V> P4kSourced<V> stated(@NotNull V value) {
    return new P4kSourced<>(value, P4kValueOrigin.UNENCRYPTED);
  }
}
