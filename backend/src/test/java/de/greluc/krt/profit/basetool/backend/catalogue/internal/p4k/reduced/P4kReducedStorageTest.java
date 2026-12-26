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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A storage slot or redirect that cannot be read leaves its object untold (REQ-P4K-003). */
class P4kReducedStorageTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String PLACE = "00000000-0000-4000-8000-000000004191";
  private static final String OTHER = "00000000-0000-4000-8000-000000004192";

  private final P4kReducedStorage storage = new P4kReducedStorage();

  @ParameterizedTest
  @ValueSource(strings = {"5", "\"yes\"", "{\"unexpected\":true}", P4kCells.UNREADABLE})
  void aSlotWithAFlagOfAnotherForm_leavesItsObjectUnreadable(@NotNull String flag) {
    storage.accept(slots(slot(PLACE, flag), slot(OTHER, "true")));

    assertThat(storage.registration(PLACE).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(storage.registration(OTHER).value()).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "null", P4kCells.UNREADABLE})
  void aSlotNobodyCanRead_mayBelongToEveryObjectWithoutOne(@NotNull String slot) {
    JsonNode row = slots(slot(OTHER, "true"), slot);
    storage.accept(row);

    assertThat(storage.registration(PLACE).gap()).isEqualTo(P4kGap.UNKNOWN);
    assertThat(P4kReducedStorage.namesEveryObject(row, P4kReducedStorage.LOCATIONS)).isFalse();
    assertThat(P4kReducedStorage.namesEveryObject(row, P4kReducedStorage.REDIRECTS)).isTrue();
  }

  @Test
  void aRedirectWithATargetOfAnotherForm_leavesItsObjectUnreadable() {
    storage.accept(
        MAPPER.readTree(
            object(
                "locations",
                cell("[]"),
                "locationRedirects",
                cell("[" + object("location", text(PLACE), "inventoryLocation", "5") + "]"))));

    assertThat(storage.inventoryOf(PLACE).gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @NotNull
  private static JsonNode slots(@NotNull String... slots) {
    return MAPPER.readTree(
        object(
            "locations",
            cell("[" + String.join(",", slots) + "]"),
            "locationRedirects",
            cell("[]")));
  }

  @NotNull
  private static String slot(@NotNull String guid, @NotNull String visible) {
    return object(
        "location",
        text(guid),
        "visibleToPlayer",
        visible,
        "lawful",
        cell("true"),
        "impoundLocation",
        cell("false"));
  }
}
