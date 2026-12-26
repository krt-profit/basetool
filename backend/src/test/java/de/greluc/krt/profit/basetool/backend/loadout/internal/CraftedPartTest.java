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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualitySlot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Covers which qualities of a crafted part count (REQ-LOADOUT-017). */
class CraftedPartTest {

  private static final BlueprintRecipePosition POSITION =
      RecipeFixtures.quality(0, 900).position();

  @Test
  void withoutANamedBlueprint_theOnlyRecipeCounts() {
    CraftingRecipe only = recipe();

    CraftedPart part = CraftedPart.of(madeFrom(null), List.of(only));

    assertThat(part.recipe()).isEqualTo(only);
    assertThat(part.blueprintGone()).isFalse();
    assertThat(part.counting()).containsExactly(Map.entry(POSITION, 900));
    assertThat(part.flagged()).isEmpty();
  }

  @Test
  void withoutANamedBlueprint_noneOfSeveralCounts() {
    CraftedPart part = CraftedPart.of(madeFrom(null), List.of(recipe(), recipe()));

    assertThat(part.recipe()).isNull();
    assertThat(part.blueprintGone()).isFalse();
    assertThat(part.flagged()).containsExactly(Map.entry(POSITION, 900));
  }

  @Test
  void aNamedBlueprintThatIsGone_isNotReplacedByTheOnlyOne() {
    CraftedPart part = CraftedPart.of(madeFrom(UUID.randomUUID()), List.of(recipe()));

    assertThat(part.recipe()).isNull();
    assertThat(part.blueprintGone()).isTrue();
    assertThat(part.counting()).isEmpty();
  }

  private static Provenance madeFrom(@Nullable UUID blueprint) {
    return new Provenance(Acquisition.CRAFTED, blueprint, Map.of(POSITION, 900));
  }

  private static CraftingRecipe recipe() {
    return new CraftingRecipe(
        UUID.randomUUID(), UUID.randomUUID(), "Panther", List.of(new QualitySlot(POSITION, null)));
  }
}
