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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedItemStats.Paths;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link P4kReducedStatForms} (REQ-P4K-003). */
class P4kReducedStatFormsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @NotNull
  private static JsonNode json(@NotNull String json) {
    return MAPPER.readTree(json.replace('`', '"'));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        Paths.CLOTHING + "|{`temperatureResistance`:5}|clothing.temperatureResistance",
        Paths.CLOTHING
            + "|{`radiationResistance`:{`maximumRadiationCapacity`:`much`}}"
            + "|clothing.radiationResistance.maximumRadiationCapacity",
        Paths.DURABILITY
            + "|{`health`:{`state`:`present`,`value`:true,`containsEncryptedSource`:false}}"
            + "|durability.health",
        Paths.RADARS
            + "|{`aimAssist`:{`distanceMinAssignment`:{`type`:`f32`,`finite`:`far`}}}"
            + "|itemRadars.aimAssist.distanceMinAssignment",
        Paths.RESOURCE_COMPONENTS + "|{`states`:5}|resourceComponents.states",
        Paths.RESOURCE_COMPONENTS + "|{`states`:[null]}|resourceComponents.states",
        Paths.RESOURCE_COMPONENTS + "|{`states`:[{`name`:5}]}|resourceComponents.states.name",
        Paths.WEAPON_ACTIONS + "|{`fireActions`:[0,null]}|weaponActions.fireActions",
        Paths.WEAPON_ACTIONS + "|{`fireActions`:[1.5]}|weaponActions.fireActions",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`fireDuringSpinUp`:`yes`}}}]}"
            + "|weaponActions.actionNodes.kind.value.fireDuringSpinUp",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`sequenceEntries`:[`next`]}}}]}"
            + "|weaponActions.actionNodes.kind.value.sequenceEntries",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`sequenceEntries`:["
            + "{`actionSourceValueOrdinal`:15}]}}}]}"
            + "|weaponActions.actionNodes.kind.value.sequenceEntries.actionSourceValueOrdinal",
        Paths.COMBAT_BASES
            + "|{`ammunitionRecordIndex`:9223372036854775808}"
            + "|weaponCombatBases.ammunitionRecordIndex",
        Paths.COMBAT_BASES + "|{`model`:{`type`:`railgun`}}|weaponCombatBases.model.type",
        Paths.WEAPON_ACTIONS + "|{`fireActions`:[0]}|weaponActions.fireActions",
        Paths.WEAPON_ACTIONS + "|{`actionNodes`:[{}],`aimAction`:-1}|weaponActions.aimAction",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`sourceValueOrdinal`:`first`}]}"
            + "|weaponActions.actionNodes.sourceValueOrdinal",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`type`:`volley`}}]}"
            + "|weaponActions.actionNodes.kind.type",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`fullDamageRangeUnit`:`feet`}}}]}"
            + "|weaponActions.actionNodes.kind.value.fullDamageRangeUnit",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`damagePerSecond`:{`type`:`sum`}}}}]}"
            + "|weaponActions.actionNodes.kind.value.damagePerSecond.type",
        Paths.AMMO_SELECTIONS
            + "|{`selection`:{`role`:`tertiary`}}"
            + "|weaponProjectileAmmoSelections.selection.role",
        Paths.RESOURCE_COMPONENTS
            + "|{`states`:[{`deltas`:[{`kind`:`transfer`}]}]}"
            + "|resourceComponents.states.deltas.kind",
        Paths.RESOURCE_COMPONENTS
            + "|{`states`:[{`deltas`:[{`consumption`:{`resource`:`Steam`}}]}]}"
            + "|resourceComponents.states.deltas.consumption.resource",
        Paths.RESOURCE_COMPONENTS
            + "|{`states`:[{`deltas`:"
            + "[{`generation`:{`resourceAmountPerSecond`:{`kind`:`unknownUnit`}}}]}]}"
            + "|resourceComponents.states.deltas.generation.resourceAmountPerSecond.kind",
        Paths.MODIFIERS + "|{`modifiers`:[{`type`:`paint`}]}|attachableModifiers.modifiers.type",
        Paths.VEHICLE_ARMOR
            + "|{`damageMultiplier`:{`kind`:`unknown`}}"
            + "|vehicleArmor.damageMultiplier.kind",
        Paths.SUIT_ARMOR + "|{`damageResistance`:5}|suitArmor.damageResistance",
        Paths.SHIELDS
            + "|{`shieldResistance`:[{`min`:`none`}]}|shieldGenerators.shieldResistance.min",
        Paths.VEHICLE_ARMOR
            + "|{`damageMultiplier`:{`damageTotal`:[1]}}"
            + "|vehicleArmor.damageMultiplier.damageTotal",
        Paths.MODIFIERS
            + "|{`modifiers`:[{`type`:`itemPortTraversal`,`value`:{`modifiers`:[{`type`:7}]}}]}"
            + "|attachableModifiers.modifiers.value.modifiers.type",
      })
  void aValueOfAnotherForm_isUnusable(String dataset, String row, String path) {
    assertThat(P4kReducedStatForms.unusable(dataset, json(row))).containsExactly(path);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        Paths.CLOTHING + "|{}",
        Paths.COMBAT_BASES + "|{`model`:{`type`:`conditional`}}",
        Paths.CLOTHING + "|{`temperatureResistance`:null}",
        Paths.CLOTHING + "|{`temperatureResistance`:{`minResistance`:null}}",
        Paths.DURABILITY + "|{`health`:{`type`:`f32`,`finite`:null}}",
        Paths.DURABILITY + "|{`health`:{`type`:`f32`,`nonFinite`:`nan`}}",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{}],"
            + "`fireActions`:[0,{`state`:`null`,`value`:null,`containsEncryptedSource`:false}]}",
        Paths.DURABILITY + "|{`health`:{`type`:`f32`,`finite`:12.5},`unread`:[null]}",
        Paths.SUIT_ARMOR + "|{`damageResistance`:{`guid`:null,`status`:`dangling`}}",
        Paths.WEAPON_ACTIONS
            + "|{`actionNodes`:[{`kind`:{`value`:{`sequenceEntries`:[1,{`weaponAction`:2}]}}}]}",
      })
  void aLackingFieldAndAValueTheSourceLeavesOut_areUsable(String dataset, String row) {
    assertThat(P4kReducedStatForms.unusable(dataset, json(row))).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        Paths.CLOTHING + "|{`temperatureResistance`:null,`radiationResistance`:{}}|true",
        Paths.CLOTHING + "|{`temperatureResistance`:null}|false",
        Paths.RESISTANCE_MACROS + "|{}|false",
        Paths.WEAPON_ACTIONS + "|{`componentOrdinal`:0,`aimAction`:null,`fireActions`:[]}|false",
      })
  void aRowThatLacksAField_isNotWhole(String dataset, String row, boolean whole) {
    assertThat(P4kReducedStatForms.isWhole(dataset, json(row))).isEqualTo(whole);
  }
}
