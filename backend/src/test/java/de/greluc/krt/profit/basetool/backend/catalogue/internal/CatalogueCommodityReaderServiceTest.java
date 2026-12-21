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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceGroupFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceTypeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every commodity for the catalogue exchange (REQ-CATX-019). */
@ExtendWith(MockitoExtension.class)
class CatalogueCommodityReaderServiceTest {

  @Mock private CatalogueCommodityFactsRepository commodities;

  @InjectMocks private CatalogueCommodityReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndTheRefiningTargetsGuid() {
    Material refined = material("Quantanium", null);
    Material ore = material("Quantanium (Ore)", null);
    ore.setType(MaterialType.RAW);
    ore.setDensityGramPerCc(2.5);
    ore.setRefinedMaterial(refined);
    ore.setP4kValueOrigins(
        P4kValueOrigins.NONE
            .confirm("type", MaterialType.RAW, MaterialType.RAW, P4kValueOrigin.UNENCRYPTED)
            .confirm("density_g_per_cc", 2.5, 2.5, P4kValueOrigin.ENCRYPTED)
            .confirm("refined_material_id", refined, refined, P4kValueOrigin.UNENCRYPTED));
    when(commodities.findAllCommodities()).thenReturn(List.of(ore, refined));
    when(commodities.findAllResourceGroups()).thenReturn(List.of());

    CatalogueCommodityFacts facts = service.allCommodities().getFirst();

    assertThat(facts.id()).isEqualTo(ore.getId());
    assertThat(facts.name()).isEqualTo("Quantanium (Ore)");
    assertThat(facts.type()).isEqualTo(new CatalogueAttested<>("RAW", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.density()).isEqualTo(new CatalogueAttested<>(2.5, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.refinedCommodityId())
        .isEqualTo(new CatalogueAttested<>(refined.getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.refinedCommodityP4kUuid()).isEqualTo(refined.getP4kUuid());
    assertThat(facts.resourceTypeGuid())
        .isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.resourceGroups()).isEmpty();
    assertThat(facts.shown()).isTrue();
  }

  @Test
  void theGroupPathRunsToTheRootAndStopsAtACycle() {
    MaterialCategory root = group("Mineral", null);
    MaterialCategory ore = group("Ore", root);
    root.setParent(ore);
    root.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm(
            "class_name", "Mineral", "Mineral", P4kValueOrigin.UNENCRYPTED));
    ore.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm("parent_id", root, root, P4kValueOrigin.UNENCRYPTED));
    Material commodity = material("Quantanium (Ore)", ore);
    when(commodities.findAllCommodities()).thenReturn(List.of(commodity));
    when(commodities.findAllResourceGroups()).thenReturn(List.of(root, ore));

    List<CatalogueResourceGroupFacts> path = service.allCommodities().getFirst().resourceGroups();

    assertThat(path)
        .extracting(
            CatalogueResourceGroupFacts::id,
            group -> group.className().origin(),
            CatalogueResourceGroupFacts::parentOrigin)
        .containsExactly(
            tuple(ore.getId(), P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED),
            tuple(root.getId(), P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aCommodityAnAdminHidOrThatHasNoSourceIsNotShown() {
    Material hidden = material("Hidden", null);
    hidden.setIsVisible(false);
    when(commodities.findAllCommodities()).thenReturn(List.of(hidden));
    when(commodities.findAllResourceGroups()).thenReturn(List.of());

    assertThat(service.allCommodities().getFirst().shown()).isFalse();
  }

  @Test
  void aCommodityCarriesTheResourceTypeOfItsSubtypeWithItsContainersAndTheirOrigins() {
    UUID box = UUID.randomUUID();
    ResourceType type = new ResourceType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setClassName("Quantanium");
    type.setValidateDefaultCargoBox(true);
    type.setP4kValueOrigins(
        P4kValueOrigins.NONE.confirm(
            "class_name", "Quantanium", "Quantanium", P4kValueOrigin.UNENCRYPTED));
    type.setCargoContainers(
        new ArrayList<>(
            List.of(
                new ResourceTypeCargoContainer("oneSCU", box, P4kValueOrigin.UNENCRYPTED),
                new ResourceTypeCargoContainer("twoSCU", null, null))));
    Material commodity = material("Quantanium (Ore)", null);
    commodity.setP4kSubtypeUuid(type.getP4kUuid());
    Material unknown = material("Agricium", null);
    unknown.setP4kSubtypeUuid(UUID.randomUUID());
    when(commodities.findAllCommodities()).thenReturn(List.of(commodity, unknown));
    when(commodities.findAllResourceGroups()).thenReturn(List.of());
    when(commodities.findAllResourceTypes()).thenReturn(List.of(type));

    List<CatalogueCommodityFacts> facts = service.allCommodities();

    assertThat(facts.getFirst().resourceType())
        .isEqualTo(
            new CatalogueResourceTypeFacts(
                type.getId(),
                type.getP4kUuid(),
                new CatalogueAttested<>("Quantanium", P4kValueOrigin.UNENCRYPTED),
                new CatalogueAttested<>(true, P4kValueOrigin.ENCRYPTED),
                List.of(
                    new CatalogueResourceTypeFacts.CargoContainer(
                        "oneSCU", box, P4kValueOrigin.UNENCRYPTED),
                    new CatalogueResourceTypeFacts.CargoContainer(
                        "twoSCU", null, P4kValueOrigin.ENCRYPTED)),
                null,
                null));
    assertThat(facts.getLast().resourceType()).isNull();
  }

  private static Material material(String name, MaterialCategory category) {
    Material row = new Material();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setName(name);
    row.setCategory(category);
    return row;
  }

  private static MaterialCategory group(String className, MaterialCategory parent) {
    MaterialCategory row = new MaterialCategory();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setName(className);
    row.setClassName(className);
    row.setParent(parent);
    return row;
  }
}
