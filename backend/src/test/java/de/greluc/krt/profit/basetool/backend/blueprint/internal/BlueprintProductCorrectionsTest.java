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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.web.BlueprintProductController;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCorrectionReader.CorrectedRecipe;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIdNameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkerDto;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Covers family keys on the overview and exact product keys in the personal editor. */
@ExtendWith(MockitoExtension.class)
class BlueprintProductCorrectionsTest {

  private static final String BASE = "Fresnel Energy LMG";
  private static final String VARIANT = "Fresnel \"Molten\" Energy LMG";
  private static final String MAGAZINE = "Fresnel Energy LMG Magazine (200 cap)";

  @Mock private BlueprintRepository recipes;
  @Mock private BlueprintCorrectionReader reader;

  private final BlueprintNameNormalizer normalizer = new BlueprintNameNormalizer();
  private final BlueprintVariantFamilyResolver families =
      new BlueprintVariantFamilyResolver(normalizer, new BlueprintVariantAliasOverrides());
  private BlueprintProductCorrections corrections;

  @BeforeEach
  void setUp() {
    ProductKeys keys = new ProductKeys(normalizer);
    corrections =
        new BlueprintProductCorrections(
            keys, reader, new BlueprintVariantFamilyCatalog(recipes, keys, families));
  }

  @Test
  void overviewGroupsGuidBackedVariantsInOneReadAndKeepsTheMagazineSeparate() {
    UUID base = UUID.randomUUID();
    UUID variant = UUID.randomUUID();
    UUID magazine = UUID.randomUUID();
    when(recipes.findActiveIdNameRows())
        .thenReturn(List.of(row(BASE, base), row(VARIANT, variant), row(MAGAZINE, magazine)));
    var first = corrected(base, BASE);
    var second = corrected(variant, VARIANT);
    var separate = corrected(magazine, MAGAZINE);
    Set<UUID> outputs = Set.of(base, variant, magazine);
    when(reader.correctedRecipes(outputs, Set.of())).thenReturn(List.of(first, second, separate));
    String family = families.familyKey(VARIANT);
    String magazineKey = families.familyKey(MAGAZINE);
    var request = new BlueprintProductCorrectionsRequest(List.of(family, magazineKey, family));

    var byRecord =
        new BlueprintProductController(null, corrections)
            .productCorrectionMarkers(request)
            .byRecord();

    assertThat(byRecord).containsOnlyKeys(family, magazineKey);
    assertThat(byRecord.get(family))
        .containsExactly(first.markers().getFirst(), second.markers().getFirst());
    assertThat(byRecord.get(magazineKey)).isEqualTo(separate.markers());
    verify(reader).correctedRecipes(outputs, Set.of());
  }

  @Test
  void aPersonalNameKeyMatchesOnlyItsOwnProductEvenWhenItIsAlsoAFamilyKey() {
    String key = families.familyKey(BASE);
    var base = corrected(null, BASE);
    String alternate = "Fresnel   Energy LMG";
    when(recipes.findActiveIdNameRows())
        .thenReturn(List.of(row(BASE, null), row(alternate, null), row(VARIANT, null)));
    when(reader.correctedRecipes(Set.of(), Set.of(BASE, alternate))).thenReturn(List.of(base));

    var byRecord = corrections.markers(List.of(key)).byRecord();

    assertThat(byRecord).containsOnlyKeys(key).containsEntry(key, base.markers());
    verify(reader).correctedRecipes(Set.of(), Set.of(BASE, alternate));
  }

  @Test
  void unknownNameSkipsTheCorrectionRead() {
    when(recipes.findActiveIdNameRows()).thenReturn(List.of(row(BASE, null)));

    assertThat(corrections.overviewMarkers(List.of("unknown")).byRecord()).isEmpty();
    verifyNoInteractions(reader);
  }

  private static BlueprintIdNameRow row(String name, @Nullable UUID output) {
    return new BlueprintIdNameRow(UUID.randomUUID(), name, output, false);
  }

  private static CorrectedRecipe corrected(@Nullable UUID output, @NotNull String name) {
    var marker =
        new CatalogueCorrectionMarkerDto(
            "craftTimeSeconds",
            null,
            "75",
            null,
            null,
            CatalogueCorrection.Source.SCMDB,
            UUID.randomUUID());
    return new CorrectedRecipe(output, name, List.of(marker));
  }
}
