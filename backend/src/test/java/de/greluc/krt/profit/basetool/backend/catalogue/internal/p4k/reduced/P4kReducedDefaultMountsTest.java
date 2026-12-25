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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kVehicleMounts;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** An item's {@code defaultMountEditability} cell of the reduced catalogue (REQ-P4K-084). */
class P4kReducedDefaultMountsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** A vehicle GUID. */
  private static final String HORNET = "e379e38c-459a-4705-be7d-49a5f5d7a928";

  /** A second vehicle GUID. */
  private static final String RELIANT = "28f22bb8-9f1c-4a46-9a39-20bcb1e5000e";

  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }

  @NotNull
  private static JsonNode present(@NotNull String value) {
    return json("{'state':'present','value':" + value + ",'containsEncryptedSource':false}");
  }

  @Test
  void eachVehicleRow_yieldsItsEditableAndUneditableMounts_inCatalogueOrder() {
    P4kDefaultMounts mounts =
        P4kReducedDefaultMounts.read(
            present(
                "{'editable':2,'uneditable':3,'presentUnmarked':4,'swapOnly':1,"
                    + "'vehicleRecordCount':2,'byVehicle':["
                    + "{'vehicleRecordIndex':7,'vehicleGuid':'"
                    + HORNET
                    + "','editable':2,'uneditable':0,'presentUnmarked':4},"
                    + "{'vehicleRecordIndex':9,'vehicleGuid':'"
                    + RELIANT
                    + "','editable':0,'uneditable':3}]}"));

    assertThat(mounts).isNotNull();
    assertThat(mounts.vehicles())
        .containsExactly(new P4kVehicleMounts(HORNET, 2, 0), new P4kVehicleMounts(RELIANT, 0, 3));
    assertThat(mounts.unknownStates()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"'editable':-2,", "'editable':1.5,", ""})
  void aCountThatIsNoNaturalNumberOrMissing_isUnreadable(@NotNull String count) {
    P4kDefaultMounts mounts =
        P4kReducedDefaultMounts.read(
            present(
                "{'byVehicle':[{'vehicleGuid':'" + HORNET + "'," + count + "'uneditable':2}]}"));

    assertThat(mounts).isNotNull();
    assertThat(mounts.unreadable()).isTrue();
    assertThat(mounts.vehicles()).containsExactly(new P4kVehicleMounts(HORNET, 0, 2));
  }

  @Test
  void aVehicleWithoutAGuid_leavesNoVehicleItsPlace() {
    P4kDefaultMounts mounts =
        P4kReducedDefaultMounts.read(
            present(
                "{'byVehicle':[{'vehicleGuid':null,'editable':1},{'vehicleGuid':'"
                    + HORNET
                    + "','editable':2}]}"));

    assertThat(mounts).isNotNull();
    assertThat(mounts.unreadable()).isTrue();
    assertThat(mounts.vehicles()).isEmpty();
  }

  @Test
  void aCountThatIsNoNumber_isUnreadable_andTheVehicleKeepsItsPlace() {
    P4kDefaultMounts mounts =
        P4kReducedDefaultMounts.read(
            present(
                "{'byVehicle':[{'vehicleGuid':'" + HORNET + "','editable':'x','uneditable':2}]}"));

    assertThat(mounts).isNotNull();
    assertThat(mounts.unreadable()).isTrue();
    assertThat(mounts.vehicles()).containsExactly(new P4kVehicleMounts(HORNET, 0, 2));
  }

  @Test
  void anUnknownCountField_isAnUnknownState_onlyWhileItCountsAMount() {
    P4kDefaultMounts mounts =
        P4kReducedDefaultMounts.read(
            present("{'editable':1,'lockedFlags':3,'retiredFlags':0,'note':'x','byVehicle':[]}"));

    assertThat(mounts).isNotNull();
    assertThat(mounts.unknownStates()).containsExactly("lockedFlags");
  }

  @ParameterizedTest
  @ValueSource(strings = {"absent", "null"})
  void aCellTheSourceLeavesOut_statesNoMounts(String state) {
    JsonNode cell =
        json(
            "{'state':'"
                + state
                + "','value':{'editable':1,'byVehicle':[{'vehicleGuid':'"
                + HORNET
                + "','editable':1}]},'containsEncryptedSource':false}");

    assertThat(P4kReducedDefaultMounts.read(cell)).isNull();
  }

  @Test
  void aRowWithoutTheCell_leavesTheMountsUnreadable() {
    assertThat(P4kReducedDefaultMounts.read(null))
        .isNotNull()
        .satisfies(mounts -> assertThat(mounts.unreadable()).isTrue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"unreadable", "unsupported", "invalid"})
  void aCellTheCatalogueCannotRead_isNoMissingValue(String state) {
    P4kDefaultMounts mounts = P4kReducedDefaultMounts.read(P4kCells.withState(state));

    assertThat(mounts).isNotNull();
    assertThat(mounts.unreadable()).isTrue();
    assertThat(mounts.vehicles()).isEmpty();
  }
}
