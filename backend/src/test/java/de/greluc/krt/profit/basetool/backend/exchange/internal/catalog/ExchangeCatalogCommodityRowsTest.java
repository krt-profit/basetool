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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import static de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.CatalogRowsOf.rowsOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceGroupFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceTypeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCargoContainerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCommodityPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogResourceTypeDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.BooleanNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.StringNode;

/** The commodities domain's rows in both variants (REQ-CATX-002, REQ-CATX-019). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogCommodityRowsTest {

  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final Instant HIDDEN = Instant.parse("2026-12-01T08:00:00Z");
  private static final UUID REFINED = UUID.randomUUID();
  private static final UUID REFINED_GUID = UUID.randomUUID();
  private static final UUID SUBTYPE = UUID.randomUUID();
  private static final UUID TYPE = UUID.randomUUID();
  private static final UUID ONE_SCU_BOX = UUID.randomUUID();
  private static final UUID TWO_SCU_BOX = UUID.randomUUID();
  private static final UUID ORE = UUID.randomUUID();
  private static final UUID ORE_GUID = UUID.randomUUID();
  private static final UUID MINERAL = UUID.randomUUID();
  private static final UUID MINERAL_GUID = UUID.randomUUID();

  @Mock private CatalogueCommodityReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsCommoditiesAndItsRedirectsAreMaterialMerges() {
    ExchangeCatalogCommodityRows rows = new ExchangeCatalogCommodityRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.COMMODITIES);
    assertThat(rows.domain().getSlug()).isEqualTo("commodities");
    assertThat(rows.redirectKind()).contains(CatalogueRedirectKind.MATERIAL);
  }

  @Test
  void aMemberRowCarriesEveryValueTheWholeGroupPathAndTheResourceType() {
    CatalogueCommodityFacts commodity =
        commodity(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, true, type(null));
    when(reader.allCommodities()).thenReturn(List.of(commodity));

    ExchangeCatalogCommodityDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(commodity.id());
    assertThat(member.guid()).isEqualTo(commodity.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.name()).isEqualTo("Quantanium (Ore)");
    assertThat(member.type()).isEqualTo("RAW");
    assertThat(member.density()).isEqualTo(2.5);
    assertThat(member.resourceTypeGuid()).isEqualTo(SUBTYPE);
    assertThat(member.refinedCommodityBt()).isEqualTo(REFINED);
    assertThat(member.refinedCommodityGuid()).isEqualTo(REFINED_GUID);
    assertThat(member.resourceGroups())
        .containsExactly(
            new ExchangeCatalogResourceGroupDto(ORE, ORE_GUID, "Ore"),
            new ExchangeCatalogResourceGroupDto(MINERAL, MINERAL_GUID, "Mineral"));
    assertThat(member.resourceType())
        .isEqualTo(
            new ExchangeCatalogResourceTypeDto(
                TYPE,
                SUBTYPE,
                "Quantanium",
                true,
                List.of(
                    new ExchangeCatalogCargoContainerDto("oneSCU", ONE_SCU_BOX),
                    new ExchangeCatalogCargoContainerDto("twoSCU", TWO_SCU_BOX))));
  }

  @Test
  void aCommodityWithoutAStoredResourceTypeDeliversNone() {
    when(reader.allCommodities())
        .thenReturn(
            List.of(commodity(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, true, null)));

    assertThat(memberRows().getFirst().resourceType()).isNull();
    assertThat(publicRows().getFirst().resourceType()).isNull();
  }

  @Test
  void aHiddenCommodityIsNotShownInTheBasetoolAndNotPublic() {
    CatalogueCommodityFacts hidden =
        commodity(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, false, null);
    when(reader.allCommodities()).thenReturn(List.of(hidden));

    assertThat(memberRows().getFirst().visibleInBasetool()).isFalse();
    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aPublicRowCarriesOnlyUnencryptedValues() {
    CatalogueCommodityFacts open =
        commodity(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, true, null);
    CatalogueCommodityFacts closed =
        commodity(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, true, null);
    when(reader.allCommodities()).thenReturn(List.of(open, closed));

    List<ExchangeCatalogCommodityPublicDto> rows = publicRows();

    assertThat(rows).extracting(ExchangeCatalogCommodityPublicDto::bt).containsExactly(open.id());
    ExchangeCatalogCommodityPublicDto row = rows.getFirst();
    assertThat(row.type()).isEqualTo("RAW");
    assertThat(row.density()).isEqualTo(2.5);
    assertThat(row.refinedCommodityGuid()).isEqualTo(REFINED_GUID);
    assertThat(row.resourceGroups())
        .containsExactly(
            new ExchangeCatalogResourceGroupDto(ORE, ORE_GUID, "Ore"),
            new ExchangeCatalogResourceGroupDto(MINERAL, MINERAL_GUID, "Mineral"));
  }

  @Test
  void thePublicGroupPathStopsBeforeTheFirstGroupWhoseParentLinkIsNotAttested() {
    CatalogueCommodityFacts oreUnlinked =
        commodity(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, true, null);
    CatalogueCommodityFacts mineralUnlinked =
        commodity(
            P4kValueOrigin.UNENCRYPTED,
            P4kValueOrigin.UNENCRYPTED,
            P4kValueOrigin.ENCRYPTED,
            true,
            null);
    when(reader.allCommodities()).thenReturn(List.of(oreUnlinked, mineralUnlinked));

    Map<UUID, ExchangeCatalogCommodityPublicDto> rows =
        publicRows().stream()
            .collect(Collectors.toMap(ExchangeCatalogCommodityPublicDto::bt, row -> row));

    assertThat(rows.get(oreUnlinked.id()).resourceGroups()).isEmpty();
    assertThat(rows.get(mineralUnlinked.id()).resourceGroups())
        .containsExactly(new ExchangeCatalogResourceGroupDto(ORE, ORE_GUID, "Ore"));
  }

  @Test
  void aPublicResourceTypeCarriesOnlyAttestedValuesAndContainers() {
    when(reader.allCommodities())
        .thenReturn(
            List.of(
                commodity(
                    P4kValueOrigin.UNENCRYPTED,
                    P4kValueOrigin.UNENCRYPTED,
                    true,
                    type(null, P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED))));

    assertThat(publicRows().getFirst().resourceType())
        .isEqualTo(
            new ExchangeCatalogResourceTypeDto(
                TYPE,
                SUBTYPE,
                null,
                null,
                List.of(new ExchangeCatalogCargoContainerDto("twoSCU", TWO_SCU_BOX))));
  }

  @Test
  void aHiddenResourceTypeOrAnUnattestedTypeLinkIsNotPublic() {
    when(reader.allCommodities())
        .thenReturn(
            List.of(
                commodity(
                    P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, true, type(HIDDEN)),
                commodity(
                    P4kValueOrigin.UNENCRYPTED,
                    P4kValueOrigin.UNENCRYPTED,
                    P4kValueOrigin.UNENCRYPTED,
                    P4kValueOrigin.ENCRYPTED,
                    true,
                    type(null))));

    assertThat(publicRows())
        .extracting(ExchangeCatalogCommodityPublicDto::resourceType)
        .containsExactly(null, null);
  }

  @Test
  void theCorrectionsOfTheCommodityAndItsGroupsAreMarkedWhereTheRowDeliversThem() {
    CatalogueCommodityFacts commodity =
        commodity(
            P4kValueOrigin.UNENCRYPTED,
            P4kValueOrigin.UNENCRYPTED,
            P4kValueOrigin.ENCRYPTED,
            true,
            null);
    when(reader.allCommodities()).thenReturn(List.of(commodity));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.COMMODITY))
        .thenReturn(
            Map.of(
                commodity.p4kUuid(),
                List.of(
                    correction("densityGramsPerCubicCentimetre", DoubleNode.valueOf(2.4)),
                    correction("typeGuid", StringNode.valueOf(ORE_GUID.toString())))));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.RESOURCE_GROUP))
        .thenReturn(
            Map.of(
                ORE_GUID,
                List.of(correction("parentGuid", StringNode.valueOf(MINERAL_GUID.toString()))),
                MINERAL_GUID,
                List.of(correction("className", StringNode.valueOf("Mineral")))));

    ExchangeCatalogCommodityDto member = memberRows().getFirst();
    ExchangeCatalogCommodityPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly(
            "/density", "/resourceGroups/0", "/resourceGroups/1", "/resourceGroups/1/className");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/density", "/resourceGroups/0");
  }

  @Test
  void theCorrectionsOfTheResourceTypeAreMarkedWhereTheRowDeliversThem() {
    CatalogueCommodityFacts commodity =
        commodity(
            P4kValueOrigin.UNENCRYPTED,
            P4kValueOrigin.UNENCRYPTED,
            true,
            type(null, P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED));
    when(reader.allCommodities()).thenReturn(List.of(commodity));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.COMMODITY))
        .thenReturn(Map.of());
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.RESOURCE_GROUP))
        .thenReturn(Map.of());
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.RESOURCE_TYPE))
        .thenReturn(
            Map.of(
                SUBTYPE,
                List.of(
                    correction("validateDefaultCargoBox", BooleanNode.FALSE),
                    correction(
                        "cargoContainers[1].entityClassGuid",
                        StringNode.valueOf(ONE_SCU_BOX.toString())))));

    ExchangeCatalogCommodityDto member = memberRows().getFirst();
    ExchangeCatalogCommodityPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly(
            "/resourceType/validateDefaultCargoBox",
            "/resourceType/cargoContainers/1/entityClassGuid");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/resourceType/cargoContainers/0/entityClassGuid");
  }

  private List<ExchangeCatalogCommodityDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogCommodityRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogCommodityDto.class);
  }

  private List<ExchangeCatalogCommodityPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogCommodityRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogCommodityPublicDto.class);
  }

  private static CatalogueResourceTypeFacts type(@Nullable Instant hiddenAt) {
    return type(hiddenAt, P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED);
  }

  private static CatalogueResourceTypeFacts type(
      @Nullable Instant hiddenAt, P4kValueOrigin valueOrigin, P4kValueOrigin secondContainer) {
    return new CatalogueResourceTypeFacts(
        TYPE,
        SUBTYPE,
        new CatalogueAttested<>("Quantanium", valueOrigin),
        new CatalogueAttested<>(true, valueOrigin),
        List.of(
            new CatalogueResourceTypeFacts.CargoContainer("oneSCU", ONE_SCU_BOX, valueOrigin),
            new CatalogueResourceTypeFacts.CargoContainer("twoSCU", TWO_SCU_BOX, secondContainer)),
        null,
        hiddenAt);
  }

  private static CatalogueCommodityFacts commodity(
      P4kValueOrigin origin,
      P4kValueOrigin oreParent,
      boolean shown,
      @Nullable CatalogueResourceTypeFacts type) {
    return commodity(origin, oreParent, P4kValueOrigin.UNENCRYPTED, shown, type);
  }

  private static CatalogueCommodityFacts commodity(
      P4kValueOrigin origin,
      P4kValueOrigin oreParent,
      P4kValueOrigin mineralParent,
      boolean shown,
      @Nullable CatalogueResourceTypeFacts type) {
    return commodity(origin, oreParent, mineralParent, origin, shown, type);
  }

  private static CatalogueCommodityFacts commodity(
      P4kValueOrigin origin,
      P4kValueOrigin oreParent,
      P4kValueOrigin mineralParent,
      P4kValueOrigin typeLink,
      boolean shown,
      @Nullable CatalogueResourceTypeFacts type) {
    return new CatalogueCommodityFacts(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Quantanium (Ore)",
        new CatalogueAttested<>("RAW", origin),
        new CatalogueAttested<>(2.5, origin),
        new CatalogueAttested<>(SUBTYPE, typeLink),
        new CatalogueAttested<>(REFINED, origin),
        REFINED_GUID,
        new CatalogueAttested<>(ORE, origin),
        List.of(
            new CatalogueResourceGroupFacts(
                ORE, ORE_GUID, new CatalogueAttested<>("Ore", origin), oreParent),
            new CatalogueResourceGroupFacts(
                MINERAL, MINERAL_GUID, new CatalogueAttested<>("Mineral", origin), mineralParent)),
        type,
        shown,
        null,
        null,
        false,
        null);
  }

  private static CatalogueCorrection correction(String path, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        path,
        null,
        raw,
        CORRECTED,
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Korrigiert.",
        "Corrected.",
        null,
        null);
  }
}
