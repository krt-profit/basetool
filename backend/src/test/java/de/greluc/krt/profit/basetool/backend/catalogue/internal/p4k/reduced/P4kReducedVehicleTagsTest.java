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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A ship's vehicle tag cells read as a list, an empty list or no statement (REQ-P4K-102). */
class P4kReducedVehicleTagsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }

  @Test
  void aPresentList_keepsItsOrder_withoutRepeatsOrBlanks() {
    JsonNode cell =
        json(
            "{'state':'present','value':['Family_A','Family_b','Family_A',' '],"
                + "'containsEncryptedSource':true}");

    assertThat(P4kReducedShips.vehicleTags(cell))
        .isEqualTo(new P4kSourced<>(List.of("Family_A", "Family_b"), ENCRYPTED));
  }

  @Test
  void anOmittedAttribute_declaresNoTags() {
    JsonNode cell = json("{'state':'absent','value':null,'containsEncryptedSource':false}");

    assertThat(P4kReducedShips.vehicleTags(cell))
        .isEqualTo(new P4kSourced<>(List.of(), UNENCRYPTED));
  }

  @Test
  void anUnreadableCell_anUnreadableTag_andACatalogueWithoutTheField_tellWhyTheyStateNothing() {
    JsonNode unreadable =
        json(
            "{'state':'unreadable','value':null,'containsEncryptedSource':null,"
                + "'missingSource':{'kind':'vehicleImplementation','paths':['a.xml']}}");

    JsonNode unreadableTag =
        json(
            "{'state':'present','containsEncryptedSource':false,'value':["
                + "{'state':'present','value':'Family_A','containsEncryptedSource':false},"
                + "{'state':'unreadable','value':null,'containsEncryptedSource':null}]}");

    assertThat(P4kReducedShips.vehicleTags(unreadable).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedShips.vehicleTags(unreadableTag).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedShips.vehicleTags(null).gap()).isEqualTo(P4kGap.UNKNOWN);
  }
}
