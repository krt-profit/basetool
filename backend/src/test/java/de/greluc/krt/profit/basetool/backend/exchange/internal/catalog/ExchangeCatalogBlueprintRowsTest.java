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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintIngredientDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintModifierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintRecipeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintReturnDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintSegmentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.IntNode;

/** The blueprints domain's rows in both variants (REQ-CATX-002, REQ-CATX-018). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogBlueprintRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID ITEM = UUID.randomUUID();
  private static final UUID ITEM_GUID = UUID.randomUUID();
  private static final UUID CATEGORY = UUID.randomUUID();
  private static final UUID CATEGORY_GUID = UUID.randomUUID();
  private static final UUID ORE = UUID.randomUUID();
  private static final UUID ORE_GUID = UUID.randomUUID();
  private static final UUID PART = UUID.randomUUID();
  private static final UUID PART_GUID = UUID.randomUUID();
  private static final UUID STAT_GUID = UUID.randomUUID();

  @Mock private CatalogueBlueprintReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsBlueprintsAndItHasNoRedirects() {
    ExchangeCatalogBlueprintRows rows = new ExchangeCatalogBlueprintRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.BLUEPRINTS);
    assertThat(rows.domain().getSlug()).isEqualTo("blueprints");
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void aMemberRowCarriesEveryValueTheRecipeAndTheReturnsWhateverTheirOrigin() {
    CatalogueBlueprintFacts blueprint =
        blueprint(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    when(reader.allBlueprints()).thenReturn(List.of(blueprint));

    ExchangeCatalogBlueprintDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(blueprint.id());
    assertThat(member.guid()).isEqualTo(blueprint.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K", "SC_WIKI");
    assertThat(member.key()).isEqualTo("BP_CRAFT_COOL_AEGS_S01");
    assertThat(member.name()).isEqualTo("Bracer");
    assertThat(member.itemBt()).isEqualTo(ITEM);
    assertThat(member.itemGuid()).isEqualTo(ITEM_GUID);
    assertThat(member.categoryBt()).isEqualTo(CATEGORY);
    assertThat(member.categoryGuid()).isEqualTo(CATEGORY_GUID);
    assertThat(member.craftTimeSeconds()).isEqualTo(90);
    assertThat(member.availableByDefault()).isFalse();
    assertThat(member.dismantleTimeSeconds()).isEqualTo(30);
    assertThat(member.dismantleEfficiency()).isEqualTo(0.5);
    assertThat(member.recipe()).isEqualTo(recipeDto(false));
    assertThat(member.dismantleReturns())
        .containsExactly(new ExchangeCatalogBlueprintReturnDto(ORE_GUID, ORE, 0.25));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void theLeadingSourceDecidesTheRetirementAndTheVisibility() {
    CatalogueBlueprintFacts hidden =
        blueprint(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, P4K_HIDDEN);
    CatalogueBlueprintFacts deleted =
        blueprint(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, null);
    when(reader.allBlueprints()).thenReturn(List.of(hidden, deleted));

    List<ExchangeCatalogBlueprintDto> members = memberRows();
    List<ExchangeCatalogBlueprintPublicDto> publics = publicRows();

    assertThat(members)
        .filteredOn(row -> row.bt().equals(hidden.id()))
        .extracting(ExchangeCatalogBlueprintDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(members)
        .filteredOn(row -> row.bt().equals(deleted.id()))
        .extracting(ExchangeCatalogBlueprintDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
    assertThat(members).noneMatch(ExchangeCatalogBlueprintDto::visibleInBasetool);
    assertThat(publics)
        .extracting(ExchangeCatalogBlueprintPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void aPublicRowCarriesOnlyUnencryptedValuesAndTheRecipeWithoutStatKeysAndBasetoolLinks() {
    CatalogueBlueprintFacts open =
        blueprint(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    CatalogueBlueprintFacts closed =
        blueprint(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueBlueprintFacts recipeOnly =
        blueprint(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allBlueprints()).thenReturn(List.of(open, closed, recipeOnly));

    List<ExchangeCatalogBlueprintPublicDto> rows = publicRows();

    assertThat(rows)
        .extracting(ExchangeCatalogBlueprintPublicDto::bt)
        .containsExactlyInAnyOrder(open.id(), recipeOnly.id());
    ExchangeCatalogBlueprintPublicDto first =
        rows.stream().filter(row -> row.bt().equals(open.id())).findFirst().orElseThrow();
    assertThat(first.key()).isEqualTo("BP_CRAFT_COOL_AEGS_S01");
    assertThat(first.itemBt()).isEqualTo(ITEM);
    assertThat(first.categoryGuid()).isEqualTo(CATEGORY_GUID);
    assertThat(first.craftTimeSeconds()).isEqualTo(90);
    assertThat(first.recipe()).isEqualTo(recipeDto(true));
    assertThat(first.dismantleReturns())
        .containsExactly(new ExchangeCatalogBlueprintReturnDto(ORE_GUID, null, 0.25));
    ExchangeCatalogBlueprintPublicDto second =
        rows.stream().filter(row -> row.bt().equals(recipeOnly.id())).findFirst().orElseThrow();
    assertThat(second.key()).isNull();
    assertThat(second.categoryBt()).isNull();
    assertThat(second.categoryGuid()).isNull();
    assertThat(second.recipe()).isEqualTo(recipeDto(true));
  }

  @Test
  void anUnattestedRecipeAndUnattestedReturnsAreNotPublic() {
    when(reader.allBlueprints())
        .thenReturn(
            List.of(blueprint(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null)));

    ExchangeCatalogBlueprintPublicDto row = publicRows().getFirst();

    assertThat(row.recipe()).isNull();
    assertThat(row.dismantleReturns()).isEmpty();
  }

  @Test
  void theCorrectionsOfTheBlueprintAreMarkedWhereTheRowDeliversThem() {
    CatalogueBlueprintFacts blueprint =
        blueprint(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    when(reader.allBlueprints()).thenReturn(List.of(blueprint));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.BLUEPRINT))
        .thenReturn(
            Map.of(
                blueprint.p4kUuid(),
                List.of(
                    correction("craftTimeSeconds", IntNode.valueOf(60)),
                    correction("tiers[0].mandatory[0].quantity", DoubleNode.valueOf(0.5)),
                    correction("tiers[0].title", IntNode.valueOf(1)))));

    ExchangeCatalogBlueprintDto member = memberRows().getFirst();
    ExchangeCatalogBlueprintPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/craftTimeSeconds", "/recipe");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/craftTimeSeconds");
  }

  private List<ExchangeCatalogBlueprintDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogBlueprintRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogBlueprintDto.class);
  }

  private List<ExchangeCatalogBlueprintPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogBlueprintRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogBlueprintPublicDto.class);
  }

  private static CatalogueBlueprintFacts blueprint(
      P4kValueOrigin origin,
      P4kValueOrigin recipeOrigin,
      Instant p4kDeletedAt,
      Instant p4kHiddenAt) {
    return new CatalogueBlueprintFacts(
        UUID.randomUUID(),
        UUID.randomUUID(),
        new CatalogueAttested<>("BP_CRAFT_COOL_AEGS_S01", origin),
        "Bracer",
        new CatalogueAttested<>(ITEM, origin),
        new CatalogueAttested<>(ITEM_GUID, origin),
        new CatalogueAttested<>(CATEGORY, origin),
        CATEGORY_GUID,
        new CatalogueAttested<>(90, origin),
        new CatalogueAttested<>(false, origin),
        new CatalogueAttested<>(30, origin),
        new CatalogueAttested<>(0.5, origin),
        p4kDeletedAt,
        p4kHiddenAt,
        true,
        null,
        new CatalogueAttested<>(recipe(), recipeOrigin),
        new CatalogueAttested<>(
            List.of(new CatalogueBlueprintRecipeFacts.Return(ORE_GUID, ORE, 0.25)), recipeOrigin));
  }

  private static CatalogueBlueprintRecipeFacts recipe() {
    CatalogueBlueprintRecipeFacts.Modifier modifier =
        new CatalogueBlueprintRecipeFacts.Modifier(
            STAT_GUID,
            "coolingRate",
            BlueprintModifierValueKind.MULTIPLIER,
            0.0,
            1000.0,
            0.9,
            1.1,
            List.of(new CatalogueBlueprintRecipeFacts.Segment(0.0, 500.0, 0.9, 1.0)));
    return new CatalogueBlueprintRecipeFacts(
        1,
        List.of(),
        List.of(
            new CatalogueBlueprintRecipeFacts.Group(
                "CASING",
                false,
                2,
                List.of(modifier),
                List.of(
                    new CatalogueBlueprintRecipeFacts.Ingredient(
                        BlueprintIngredientKind.RESOURCE,
                        ORE_GUID,
                        null,
                        ORE,
                        null,
                        0.5,
                        null,
                        300),
                    new CatalogueBlueprintRecipeFacts.Ingredient(
                        BlueprintIngredientKind.ITEM,
                        null,
                        PART_GUID,
                        null,
                        PART,
                        null,
                        2,
                        null)))));
  }

  private static ExchangeCatalogBlueprintRecipeDto recipeDto(boolean publicOnly) {
    return new ExchangeCatalogBlueprintRecipeDto(
        1,
        List.of(),
        List.of(
            new ExchangeCatalogBlueprintGroupDto(
                "CASING",
                false,
                2,
                List.of(
                    new ExchangeCatalogBlueprintModifierDto(
                        STAT_GUID,
                        publicOnly ? null : "coolingRate",
                        "MULTIPLIER",
                        0.0,
                        1000.0,
                        0.9,
                        1.1,
                        List.of(new ExchangeCatalogBlueprintSegmentDto(0.0, 500.0, 0.9, 1.0)))),
                List.of(
                    new ExchangeCatalogBlueprintIngredientDto(
                        "RESOURCE", ORE_GUID, null, publicOnly ? null : ORE, null, 0.5, null, 300),
                    new ExchangeCatalogBlueprintIngredientDto(
                        "ITEM", null, PART_GUID, null, publicOnly ? null : PART, null, 2, null)))));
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
