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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Reads the display name key of a port, which only a localisation key may be (REQ-P4K-040). */
class P4kReducedLoadoutsTest {

  @ParameterizedTest
  @CsvSource({
    "@itemport_slot, false, @itemport_slot, true",
    "@LOC_PLACEHOLDER, false, , true",
    "@itemport_slot, true, , true",
    "Weapon Slot, true, , true",
    "'', true, , true",
    "Weapon Slot, false, , false",
    "'', false, , false"
  })
  void aDisplayNameKey_isAKeyOfAnOpenSource_andAnotherTextOfOneCannotBeUsed(
      @NotNull String text, boolean encrypted, String key, boolean usable) {
    P4kLoadoutDto loadout = P4kReducedLoadouts.loadout(loadout(text, encrypted));

    assertThat(loadout.ports())
        .singleElement()
        .satisfies(port -> assertThat(port.displayNameKey()).isEqualTo(key));
    assertThat(loadout.unusable().contains("ports.displayNameKey")).isEqualTo(!usable);
  }

  @NotNull
  private static ObjectNode loadout(@NotNull String text, boolean encrypted) {
    ObjectNode loadout = JsonMapper.shared().createObjectNode();
    loadout
        .putArray("ports")
        .addObject()
        .putObject("displayNameKey")
        .put("state", "present")
        .put("value", text)
        .put("containsEncryptedSource", encrypted);
    return loadout;
  }
}
