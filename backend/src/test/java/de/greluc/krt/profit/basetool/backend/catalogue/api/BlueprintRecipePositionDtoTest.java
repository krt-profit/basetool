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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

/** A stored recipe position reads as the slot path of the p4kx formula contract (REQ-P4K-027). */
class BlueprintRecipePositionDtoTest {

  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void aMandatoryPosition_writesAMandatoryStepThenOneOptionStepPerIndex() {
    BlueprintRecipePosition position =
        new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(2, 0));

    assertThat(json.writeValueAsString(BlueprintRecipePositionDto.of(position)))
        .isEqualTo(
            "{\"tierIndex\":0,\"slotPath\":[{\"type\":\"mandatory\"},"
                + "{\"type\":\"option\",\"index\":2},{\"type\":\"option\",\"index\":0}]}");
  }

  @Test
  void anOptionalPosition_writesTheOptionalCostsIndexFirst() {
    BlueprintRecipePosition position =
        new BlueprintRecipePosition(1, BlueprintCostRoot.OPTIONAL, 3, List.of());

    assertThat(json.writeValueAsString(BlueprintRecipePositionDto.of(position)))
        .isEqualTo("{\"tierIndex\":1,\"slotPath\":[{\"type\":\"optional\",\"index\":3}]}");
  }

  @Test
  void aSlotPath_readsBackAsTheStoredPosition() {
    BlueprintRecipePosition mandatory =
        new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(2, 0));
    BlueprintRecipePosition optional =
        new BlueprintRecipePosition(1, BlueprintCostRoot.OPTIONAL, 3, List.of(1));

    assertThat(BlueprintRecipePositionDto.of(mandatory).toPosition()).isEqualTo(mandatory);
    assertThat(BlueprintRecipePositionDto.of(optional).toPosition()).isEqualTo(optional);
  }

  @Test
  void aMalformedSlotPath_readsAsNoPosition() {
    BlueprintSlotStepDto option = new BlueprintSlotStepDto(BlueprintSlotStepType.OPTION, 0);

    assertThat(new BlueprintRecipePositionDto(0, List.of()).toPosition()).isNull();
    assertThat(new BlueprintRecipePositionDto(0, List.of(option)).toPosition()).isNull();
    assertThat(
            new BlueprintRecipePositionDto(
                    0, List.of(new BlueprintSlotStepDto(BlueprintSlotStepType.OPTIONAL, null)))
                .toPosition())
        .isNull();
    assertThat(
            new BlueprintRecipePositionDto(
                    0,
                    List.of(
                        new BlueprintSlotStepDto(BlueprintSlotStepType.MANDATORY, null),
                        new BlueprintSlotStepDto(BlueprintSlotStepType.OPTION, null)))
                .toPosition())
        .isNull();
  }

  @Test
  void theMapper_carriesTheGroupsAndModifiersPositionsAndLeavesAWikiSlotWithout() {
    Blueprint blueprint = new Blueprint();
    BlueprintRequirementGroup p4kSlot = new BlueprintRequirementGroup();
    p4kSlot.setOrderIndex(0);
    p4kSlot.setRecipePosition(
        new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(1)));
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setOrderIndex(0);
    modifier.setRecipePosition(
        new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(1, 0)));
    p4kSlot.addModifier(modifier);
    blueprint.addRequirementGroup(p4kSlot);
    BlueprintRequirementGroup wikiSlot = new BlueprintRequirementGroup();
    wikiSlot.setOrderIndex(1);
    blueprint.addRequirementGroup(wikiSlot);

    BlueprintDto dto = Mappers.getMapper(BlueprintMapper.class).toDto(blueprint);

    assertThat(dto.requirementGroups().getFirst().recipePosition())
        .isEqualTo(
            new BlueprintRecipePositionDto(
                0,
                List.of(
                    new BlueprintSlotStepDto(BlueprintSlotStepType.MANDATORY, null),
                    new BlueprintSlotStepDto(BlueprintSlotStepType.OPTION, 1))));
    assertThat(
            dto.requirementGroups().getFirst().modifiers().getFirst().recipePosition().slotPath())
        .hasSize(3);
    assertThat(dto.requirementGroups().get(1).recipePosition()).isNull();
  }
}
