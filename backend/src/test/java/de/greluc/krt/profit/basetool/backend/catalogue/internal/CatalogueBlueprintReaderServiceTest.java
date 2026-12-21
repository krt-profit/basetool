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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintPoolFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every blueprint and blueprint pool for the catalogue exchange. */
@ExtendWith(MockitoExtension.class)
class CatalogueBlueprintReaderServiceTest {

  private static final UUID ORE_GUID = UUID.randomUUID();
  private static final UUID STAT_GUID = UUID.randomUUID();

  @Mock private CatalogueBlueprintFactsRepository blueprints;

  @InjectMocks private CatalogueBlueprintReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndAnUnattestedOneIsEncrypted() {
    Blueprint row = blueprint();
    row.setP4kValueOrigins(
        P4kValueOrigins.NONE
            .confirm("scwiki_key", "BP_COOL", "BP_COOL", P4kValueOrigin.UNENCRYPTED)
            .confirm("craft_time_seconds", 90, 90, P4kValueOrigin.ENCRYPTED)
            .confirm(
                "category_id", row.getCategory(), row.getCategory(), P4kValueOrigin.UNENCRYPTED));
    when(blueprints.findAllWithCategory()).thenReturn(List.of(row));

    CatalogueBlueprintFacts facts = service.allBlueprints().getFirst();

    assertThat(facts.id()).isEqualTo(row.getId());
    assertThat(facts.p4kUuid()).isEqualTo(row.getP4kUuid());
    assertThat(facts.key())
        .isEqualTo(new CatalogueAttested<>("BP_COOL", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.name()).isEqualTo("Bracer");
    assertThat(facts.craftTimeSeconds())
        .isEqualTo(new CatalogueAttested<>(90, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.categoryId())
        .isEqualTo(new CatalogueAttested<>(row.getCategory().getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.categoryP4kUuid()).isEqualTo(row.getCategory().getP4kUuid());
    assertThat(facts.availableByDefault())
        .isEqualTo(new CatalogueAttested<>(true, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.itemId()).isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.scwikiKnown()).isFalse();
    assertThat(facts.recipe()).isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.dismantleReturns())
        .isEqualTo(new CatalogueAttested<>(List.of(), P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void theStoredRecipeAndReturnsCarryTheirAttestedOriginWithoutGameTexts() {
    Blueprint row = blueprint();
    Material ore = new Material();
    ore.setId(UUID.randomUUID());
    recipe(ore).writeTo(row);
    P4kBlueprintRecipe.writeReturns(
        row, List.of(new P4kBlueprintRecipe.Return(ORE_GUID, ore, "Quantanium", 0.25)));
    Object recipeValues = P4kRecipeOriginValues.of(P4kBlueprintRecipe.stored(row));
    row.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm(
            P4kBlueprintValues.RECIPE, recipeValues, recipeValues, P4kValueOrigin.UNENCRYPTED));
    when(blueprints.findAllWithCategory()).thenReturn(List.of(row));

    CatalogueBlueprintFacts facts = service.allBlueprints().getFirst();

    assertThat(facts.recipe().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(facts.recipe().value())
        .isEqualTo(
            new CatalogueBlueprintRecipeFacts(
                1,
                List.of(),
                List.of(
                    new CatalogueBlueprintRecipeFacts.Group(
                        "CASING",
                        false,
                        1,
                        List.of(
                            new CatalogueBlueprintRecipeFacts.Modifier(
                                STAT_GUID,
                                "coolingRate",
                                BlueprintModifierValueKind.MULTIPLIER,
                                0.0,
                                1000.0,
                                0.9,
                                1.1,
                                List.of(
                                    new CatalogueBlueprintRecipeFacts.Segment(
                                        0.0, 500.0, 0.9, 1.0)))),
                        List.of(
                            new CatalogueBlueprintRecipeFacts.Ingredient(
                                BlueprintIngredientKind.RESOURCE,
                                ORE_GUID,
                                null,
                                ore.getId(),
                                null,
                                0.5,
                                null,
                                300))))));
    assertThat(facts.dismantleReturns())
        .isEqualTo(
            new CatalogueAttested<>(
                List.of(new CatalogueBlueprintRecipeFacts.Return(ORE_GUID, ore.getId(), 0.25)),
                P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void everyPoolKeepsAllItsSlotsInListOrderWithTheirBlueprintAndOrigin() {
    Blueprint row = blueprint();
    UUID unknown = UUID.randomUUID();
    Instant deleted = Instant.parse("2026-12-01T00:00:00Z");
    BlueprintPool pool = new BlueprintPool();
    pool.setId(UUID.randomUUID());
    pool.setP4kUuid(UUID.randomUUID());
    pool.setClassName("BP_POOL_COOLERS");
    pool.setTotalWeight(6.0);
    pool.setP4kDeletedAt(deleted);
    pool.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm(
            "class_name", "BP_POOL_COOLERS", "BP_POOL_COOLERS", P4kValueOrigin.UNENCRYPTED));
    pool.setSlots(
        new ArrayList<>(
            Arrays.asList(
                new BlueprintPoolSlot(row.getP4kUuid(), 3.0, P4kValueOrigin.UNENCRYPTED),
                new BlueprintPoolSlot(unknown, 1.0, P4kValueOrigin.UNENCRYPTED),
                new BlueprintPoolSlot(null, 1.0, P4kValueOrigin.UNENCRYPTED),
                new BlueprintPoolSlot(row.getP4kUuid(), 1.0, null))));
    when(blueprints.findAllWithCategory()).thenReturn(List.of(row));
    when(blueprints.findAllPoolsWithSlots()).thenReturn(List.of(pool));

    CatalogueBlueprintPoolFacts facts = service.allPools().getFirst();

    assertThat(facts.id()).isEqualTo(pool.getId());
    assertThat(facts.p4kUuid()).isEqualTo(pool.getP4kUuid());
    assertThat(facts.p4kDeletedAt()).isEqualTo(deleted);
    assertThat(facts.className())
        .isEqualTo(new CatalogueAttested<>("BP_POOL_COOLERS", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.totalWeight())
        .isEqualTo(new CatalogueAttested<>(6.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.slots())
        .containsExactly(
            new CatalogueBlueprintPoolFacts.Slot(
                row.getP4kUuid(), row.getId(), 3.0, P4kValueOrigin.UNENCRYPTED),
            new CatalogueBlueprintPoolFacts.Slot(unknown, null, 1.0, P4kValueOrigin.UNENCRYPTED),
            new CatalogueBlueprintPoolFacts.Slot(null, null, 1.0, P4kValueOrigin.UNENCRYPTED),
            new CatalogueBlueprintPoolFacts.Slot(
                row.getP4kUuid(), row.getId(), 1.0, P4kValueOrigin.ENCRYPTED));
  }

  private static P4kBlueprintRecipe recipe(Material ore) {
    return new P4kBlueprintRecipe(
        1,
        List.of(),
        List.of(
            new P4kBlueprintRecipe.Group(
                "CASING",
                false,
                1,
                List.of(
                    new P4kBlueprintRecipe.Modifier(
                        STAT_GUID,
                        "coolingRate",
                        "Cooling Rate",
                        BlueprintModifierValueKind.MULTIPLIER,
                        0.0,
                        1000.0,
                        0.9,
                        1.1,
                        List.of(new P4kBlueprintRecipe.Segment(0.0, 500.0, 0.9, 1.0)),
                        null)),
                List.of(
                    new P4kBlueprintRecipe.Line(
                        BlueprintIngredientKind.RESOURCE,
                        ORE_GUID,
                        null,
                        ore,
                        null,
                        "Quantanium",
                        0.5,
                        null,
                        300)),
                null)));
  }

  private static Blueprint blueprint() {
    BlueprintCategory category = new BlueprintCategory();
    category.setId(UUID.randomUUID());
    category.setP4kUuid(UUID.randomUUID());
    Blueprint row = new Blueprint();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setScwikiKey("BP_COOL");
    row.setOutputName("Bracer");
    row.setCategory(category);
    row.setCraftTimeSeconds(90);
    row.setIsAvailableByDefault(true);
    return row;
  }
}
