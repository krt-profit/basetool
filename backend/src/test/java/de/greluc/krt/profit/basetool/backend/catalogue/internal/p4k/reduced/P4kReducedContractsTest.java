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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** What a contract cannot tell because of the form of a marker or a key (REQ-P4K-003). */
class P4kReducedContractsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String GUID = "00000000-0000-4000-8000-000000004197";

  @ParameterizedTest
  @ValueSource(
      strings = {
        "5",
        "{\"/standingRequirements\":5}",
        "{\"/standingRequirements/0/level\":{\"containsEncryptedSource\":\"no\"}}"
      })
  void aStandingRequirementWithAnUnreadableMarker_makesTheListUnreadable(@NotNull String origins) {
    ObjectNode row = row();
    row.putArray("standingRequirements").addObject().put("level", "min").put("exclude", false);
    row.set("fieldOrigins", MAPPER.readTree(origins));

    assertThat(contract(row).standingRequirements().gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"5", "{\"recordIndex\":\"one\"}", "{\"recordIndex\":1,\"handlerIndex\":[]}"})
  void aContractWithoutAReadableSource_hasAnUnreadableDescription(@NotNull String source) {
    ObjectNode row = row();
    row.set("source", MAPPER.readTree(source));

    assertThat(P4kLocalisedText.isUnreadable(contract(row).description())).isTrue();
  }

  @Test
  void aSourceTwoContractsState_leavesTheDescriptionOfBothUnreadable() {
    P4kReducedContracts contracts = new P4kReducedContracts();
    for (int copy = 0; copy < 2; copy++) {
      ObjectNode row = row();
      row.putObject("source").put("recordIndex", 1);
      contracts.accept(P4kReducedContracts.CONTRACTS, row);
    }
    ObjectNode title = MAPPER.createObjectNode();
    title.putObject("contract").put("recordIndex", 1);
    title.putNull("description");
    contracts.accept(P4kReducedContracts.MISSION_TITLES, title);

    assertThat(contracts.build(new P4kReducedTexts()))
        .hasSize(2)
        .allMatch(contract -> P4kLocalisedText.isUnreadable(contract.description()));
  }

  @NotNull
  private static ObjectNode row() {
    return MAPPER.createObjectNode().put("guid", GUID).put("debugName", "Haul");
  }

  @NotNull
  private static P4kContractDto contract(@NotNull ObjectNode row) {
    P4kReducedContracts contracts = new P4kReducedContracts();
    contracts.accept(P4kReducedContracts.CONTRACTS, row);
    return contracts.build(new P4kReducedTexts()).getFirst();
  }
}
