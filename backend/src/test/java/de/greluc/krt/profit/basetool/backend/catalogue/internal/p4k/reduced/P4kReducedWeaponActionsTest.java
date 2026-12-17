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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The action graph of a weapon: its fire modes, their tool values and its tractor beam
 * (REQ-P4K-030, REQ-P4K-082).
 */
class P4kReducedWeaponActionsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** Levels of a chain whose nodes each list the next twice: 2^13 - 1 nodes to walk. */
  private static final int DOUBLINGS = 12;

  /** The fire rate of the fire mode the graphs end in. */
  private static final double FIRE_RATE = 600;

  @NotNull
  private static ObjectNode node(@NotNull String type, @NotNull ObjectNode value) {
    ObjectNode node = MAPPER.createObjectNode();
    node.putObject("kind").put("type", type).set("value", value);
    return node;
  }

  @NotNull
  private static ObjectNode parallel(int... children) {
    ObjectNode value = MAPPER.createObjectNode();
    ArrayNode actions = value.putArray("weaponActions");
    for (int child : children) {
      actions.add(child);
    }
    return node("parallel", value);
  }

  @NotNull
  private static ObjectNode single() {
    return node("single", MAPPER.createObjectNode().put("fireRate", FIRE_RATE));
  }

  @NotNull
  private static ObjectNode tractorBeam(double maxForce) {
    return node("tractorBeam", MAPPER.createObjectNode().put("maxForce", maxForce));
  }

  @NotNull
  private static ObjectNode row(
      @Nullable Integer aimAction, @NotNull List<Integer> fireActions, ObjectNode... nodes) {
    ObjectNode row = MAPPER.createObjectNode();
    row.putArray("actionNodes").addAll(List.of(nodes));
    ArrayNode roots = row.putArray("fireActions");
    fireActions.forEach(roots::add);
    if (aimAction != null) {
      row.put("aimAction", aimAction);
    }
    return row;
  }

  @NotNull
  private static ObjectNode[] doublingChain() {
    ObjectNode[] nodes = new ObjectNode[DOUBLINGS + 1];
    for (int index = 0; index < DOUBLINGS; index++) {
      nodes[index] = parallel(index + 1, index + 1);
    }
    nodes[DOUBLINGS] = single();
    return nodes;
  }

  @Test
  void aNodeThatListsItself_isNotFollowedAgain() {
    P4kReducedWeaponActions.Read read =
        P4kReducedWeaponActions.read(row(null, List.of(0), parallel(1), parallel(1, 2), single()));

    assertThat(read.fireActions())
        .extracting(P4kItemStats.FireAction::fireRate)
        .containsExactly(FIRE_RATE);
  }

  @Test
  void eachFireModeSlot_takesTheKindOfItsRootNode() {
    P4kReducedWeaponActions.Read read =
        P4kReducedWeaponActions.read(
            row(
                null,
                List.of(0, 2, 3, 4),
                parallel(1),
                single(),
                node("charged", MAPPER.createObjectNode()),
                node("dynamicConditional", MAPPER.createObjectNode()),
                tractorBeam(5)));

    assertThat(read.modeKinds())
        .containsExactly(
            WeaponFireModeKind.PARALLEL,
            WeaponFireModeKind.CHARGED,
            WeaponFireModeKind.CONDITIONAL,
            WeaponFireModeKind.TRACTOR);
  }

  @Test
  void aToolBeamSlot_takesTheKindOfItsBeam_andItsValues() {
    P4kReducedWeaponActions.Read read =
        P4kReducedWeaponActions.read(
            row(
                null,
                List.of(0, 1, 2, 3),
                node(
                    "salvageRepair",
                    MAPPER
                        .createObjectNode()
                        .put("maxHealthRepairRate", 10)
                        .put("maxDamageMapRepairRate", 12)
                        .put("materialEfficiency", 0.8)),
                node("healingBeam", MAPPER.createObjectNode().put("mSCUPerSec", 8)),
                node("gatheringBeam", MAPPER.createObjectNode().put("collectionRate", 4)),
                tractorBeam(5)));

    assertThat(read.modeKinds())
        .containsExactly(
            WeaponFireModeKind.SALVAGE_REPAIR,
            WeaponFireModeKind.HEALING,
            WeaponFireModeKind.GATHERING,
            WeaponFireModeKind.TRACTOR);
    assertThat(read.modeTools())
        .containsOnly(
            Map.entry(0, new P4kItemStats.Tool(10.0, 12.0, 0.8, null, null)),
            Map.entry(1, new P4kItemStats.Tool(null, null, null, 8.0, null)),
            Map.entry(2, new P4kItemStats.Tool(null, null, null, null, 4.0)));
  }

  @Test
  void aToolBeamWithoutAPositiveValue_statesNoToolValues() {
    P4kReducedWeaponActions.Read read =
        P4kReducedWeaponActions.read(
            row(
                null,
                List.of(0, 1),
                node("gatheringBeam", MAPPER.createObjectNode().put("collectionRate", 0)),
                node("healingBeam", MAPPER.createObjectNode())));

    assertThat(read.modeKinds())
        .containsExactly(WeaponFireModeKind.GATHERING, WeaponFireModeKind.HEALING);
    assertThat(read.modeTools()).isEmpty();
  }

  @Test
  void theFirstTractorBeam_isFoundPastANodeThatListsItself() {
    P4kReducedWeaponActions.Read read =
        P4kReducedWeaponActions.read(
            row(0, List.of(), parallel(0, 1), tractorBeam(5), tractorBeam(7)));

    assertThat(read.tractorBeam()).isNotNull();
    assertThat(read.tractorBeam().maxForce()).isEqualTo(5.0);
  }

  @Test
  void fireModesThatExpandPastTheVisitLimit_refuseTheCatalogue() {
    ObjectNode row = row(null, List.of(0), doublingChain());

    assertThatThrownBy(() -> P4kReducedWeaponActions.read(row))
        .isInstanceOf(P4kCatalogueFormatException.class);
  }

  @Test
  void anAimGraphThatExpandsPastTheVisitLimit_refusesTheCatalogue() {
    ObjectNode row = row(0, List.of(), doublingChain());

    assertThatThrownBy(() -> P4kReducedWeaponActions.read(row))
        .isInstanceOf(P4kCatalogueFormatException.class);
  }
}
