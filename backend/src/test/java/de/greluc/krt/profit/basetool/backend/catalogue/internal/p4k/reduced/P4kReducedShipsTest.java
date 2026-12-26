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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The cargo facts of a ship keep apart what the export leaves out and what cannot be read. */
class P4kReducedShipsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String GUID = "00000000-0000-4000-8000-000000004195";

  @Test
  void aCompleteFreight_statesItsCapacity() {
    P4kShipDto ship = ship("{\"scu\":14,\"scuComplete\":true,\"freight\":" + freight("12") + "}");

    assertThat(ship.freight().scu()).isEqualTo(new P4kSourced<>(12.0, P4kValueOrigin.UNENCRYPTED));
    assertThat(ship.freight().complete())
        .isEqualTo(new P4kSourced<>(true, P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void anExportWithoutTheFreight_doesNotTell() {
    P4kShipDto ship = ship("{\"scu\":14,\"scuComplete\":true}");

    assertThat(ship.freight().scu().gap()).isEqualTo(P4kGap.UNKNOWN);
    assertThat(ship.freight().complete().gap()).isEqualTo(P4kGap.UNKNOWN);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "5",
        "{\"scu\":\"twelve\",\"complete\":true,\"containsEncryptedSource\":false}",
        "{\"scu\":12,\"complete\":5,\"containsEncryptedSource\":false}",
        "{\"scu\":12,\"complete\":true,\"containsEncryptedSource\":\"no\"}"
      })
  void aFreightOfAnotherForm_isUnreadable(@NotNull String freight) {
    P4kShipDto ship = ship("{\"scu\":14,\"scuComplete\":true,\"freight\":" + freight + "}");

    assertThat(ship.freight().scu().gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "\"yes\"", "[]"})
  void aTotalNobodyCanTellToBeComplete_isUnreadable(@NotNull String complete) {
    P4kShipDto ship = ship("{\"scu\":14,\"scuComplete\":" + complete + "}");

    assertThat(ship.cargoScu().gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @NotNull
  private static String freight(@NotNull String scu) {
    return "{\"scu\":" + scu + ",\"complete\":true,\"containsEncryptedSource\":false}";
  }

  @NotNull
  private static P4kShipDto ship(@NotNull String cargo) {
    P4kReducedShips ships = new P4kReducedShips();
    ships.accept(P4kReducedShips.SHIPS, MAPPER.createObjectNode().put("guid", GUID));
    ObjectNode facts = MAPPER.createObjectNode().put("shipGuid", GUID);
    facts.set("cargo", MAPPER.readTree(cargo));
    ships.accept(P4kReducedShips.BASE_FACTS, facts);
    return ships
        .build(new P4kReducedTexts(), _ -> P4kSourced.absent(), new P4kReducedPowerPools())
        .getFirst();
  }
}
