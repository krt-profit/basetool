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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintGroupDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintIngredientDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintModifierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintRecipeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintReturnDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintSegmentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code blueprints} (REQ-CATX-018): the member variant carries
 * every row with every value, its recipe and its dismantle returns, the public variant each value
 * only when the unencrypted game data attests it and only rows with at least one such value; each
 * variant marks the corrected values it delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogBlueprintRows implements ExchangeCatalogRowSource {

  /** Orders the blueprints by their id's text. */
  private static final Comparator<CatalogueBlueprintFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueBlueprintReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.BLUEPRINTS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueBlueprintFacts> sorted = new ArrayList<>(reader.allBlueprints());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.BLUEPRINT);
    return switch (variant) {
      case MEMBER -> sorted.stream().map(row -> memberRow(row, byRecord)).toList();
      case PUBLIC ->
          sorted.stream().map(row -> publicRow(row, byRecord)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a blueprint to its member row, every value whatever its origin.
   *
   * @param blueprint the blueprint
   * @param byRecord the blueprint records' corrections by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogBlueprintDto memberRow(
      @NotNull CatalogueBlueprintFacts blueprint,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(blueprint);
    ExchangeCatalogRetiredDto retired = state.retired();
    CatalogueBlueprintRecipeFacts recipe = blueprint.recipe().value();
    return new ExchangeCatalogBlueprintDto(
        blueprint.id(),
        blueprint.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        blueprint.key().value(),
        blueprint.name(),
        blueprint.itemId().value(),
        blueprint.itemGuid().value(),
        blueprint.categoryId().value(),
        blueprint.categoryP4kUuid(),
        blueprint.craftTimeSeconds().value(),
        blueprint.availableByDefault().value(),
        blueprint.dismantleTimeSeconds().value(),
        blueprint.dismantleEfficiency().value(),
        recipe == null ? null : recipe(recipe, false),
        returns(blueprint.dismantleReturns().value(), false),
        ExchangeCatalogCorrections.member(
            ExchangeCatalogCorrections.of(byRecord, blueprint.p4kUuid(), blueprint.p4kDeletedAt()),
            new ExchangeCatalogBlueprintCorrectionPlacement(blueprint, false)));
  }

  /**
   * Maps a blueprint to its public row: none for a row a review hid or a source other than the P4K
   * deletion retired, or for a row without a single unencrypted value. The correction markers never
   * make a row public.
   *
   * @param blueprint the blueprint
   * @param byRecord the blueprint records' corrections by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogBlueprintPublicDto> publicRow(
      @NotNull CatalogueBlueprintFacts blueprint,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(blueprint);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    CatalogueBlueprintRecipeFacts recipe = blueprint.recipe().unencryptedValue();
    List<CatalogueBlueprintRecipeFacts.Return> returns =
        blueprint.dismantleReturns().unencryptedValue();
    boolean columnPublic =
        Stream.of(
                blueprint.key(),
                blueprint.itemId(),
                blueprint.itemGuid(),
                blueprint.categoryId(),
                blueprint.craftTimeSeconds(),
                blueprint.availableByDefault(),
                blueprint.dismantleTimeSeconds(),
                blueprint.dismantleEfficiency())
            .anyMatch(CatalogueAttested::unencrypted);
    if (!columnPublic && recipe == null && (returns == null || returns.isEmpty())) {
      return Optional.empty();
    }
    boolean categoryPublic = blueprint.categoryId().unencrypted();
    return Optional.of(
        new ExchangeCatalogBlueprintPublicDto(
            blueprint.id(),
            blueprint.p4kUuid(),
            state.retired(),
            blueprint.key().unencryptedValue(),
            blueprint.itemId().unencryptedValue(),
            blueprint.itemGuid().unencryptedValue(),
            blueprint.categoryId().unencryptedValue(),
            categoryPublic ? blueprint.categoryP4kUuid() : null,
            blueprint.craftTimeSeconds().unencryptedValue(),
            blueprint.availableByDefault().unencryptedValue(),
            blueprint.dismantleTimeSeconds().unencryptedValue(),
            blueprint.dismantleEfficiency().unencryptedValue(),
            recipe == null ? null : recipe(recipe, true),
            returns(returns, true),
            ExchangeCatalogCorrections.publicOf(
                ExchangeCatalogCorrections.of(
                    byRecord, blueprint.p4kUuid(), blueprint.p4kDeletedAt()),
                new ExchangeCatalogBlueprintCorrectionPlacement(blueprint, true))));
  }

  /**
   * Maps a recipe.
   *
   * @param recipe the recipe
   * @param publicOnly whether the stat keys and Basetool links, which no attestation covers, are
   *     left out
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogBlueprintRecipeDto recipe(
      @NotNull CatalogueBlueprintRecipeFacts recipe, boolean publicOnly) {
    return new ExchangeCatalogBlueprintRecipeDto(
        recipe.requiredGroupCount(),
        modifiers(recipe.modifiers(), publicOnly),
        recipe.groups().stream()
            .map(group ->
                new ExchangeCatalogBlueprintGroupDto(
                    group.key(),
                    group.optional(),
                    group.requiredCount(),
                    modifiers(group.modifiers(), publicOnly),
                    group.ingredients().stream()
                        .map(line -> ingredient(line, publicOnly))
                        .toList()))
            .toList());
  }

  /**
   * Maps modifiers.
   *
   * @param modifiers the modifiers
   * @param publicOnly whether the stat key is left out
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogBlueprintModifierDto> modifiers(
      @NotNull List<CatalogueBlueprintRecipeFacts.Modifier> modifiers, boolean publicOnly) {
    return modifiers.stream()
        .map(modifier ->
            new ExchangeCatalogBlueprintModifierDto(
                modifier.propertyGuid(),
                publicOnly ? null : modifier.propertyKey(),
                modifier.valueKind() == null ? null : modifier.valueKind().name(),
                modifier.qualityMin(),
                modifier.qualityMax(),
                modifier.atMinQuality(),
                modifier.atMaxQuality(),
                modifier.segments().stream()
                    .map(segment ->
                        new ExchangeCatalogBlueprintSegmentDto(
                            segment.qualityMin(),
                            segment.qualityMax(),
                            segment.atStart(),
                            segment.atEnd()))
                    .toList()))
        .toList();
  }

  /**
   * Maps an ingredient.
   *
   * @param line the ingredient
   * @param publicOnly whether the Basetool links are left out
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogBlueprintIngredientDto ingredient(
      @NotNull CatalogueBlueprintRecipeFacts.Ingredient line, boolean publicOnly) {
    return new ExchangeCatalogBlueprintIngredientDto(
        line.kind().name(),
        line.resourceGuid(),
        line.itemGuid(),
        publicOnly ? null : line.commodityId(),
        publicOnly ? null : line.itemId(),
        line.quantityScu(),
        line.quantityUnits(),
        line.minQuality());
  }

  /**
   * Maps dismantle returns.
   *
   * @param returns the returns, or {@code null} when the variant delivers none
   * @param publicOnly whether the Basetool links are left out
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogBlueprintReturnDto> returns(
      @Nullable List<CatalogueBlueprintRecipeFacts.Return> returns, boolean publicOnly) {
    return returns == null
        ? List.of()
        : returns.stream()
            .map(line ->
                new ExchangeCatalogBlueprintReturnDto(
                    line.resourceGuid(),
                    publicOnly ? null : line.commodityId(),
                    line.quantityScu()))
            .toList();
  }

  /**
   * Derives a blueprint's source state; no UEX source knows a blueprint.
   *
   * @param blueprint the blueprint
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueBlueprintFacts blueprint) {
    return new ExchangeCatalogRowState(
        blueprint.p4kUuid() != null,
        blueprint.p4kHiddenAt(),
        blueprint.p4kDeletedAt(),
        blueprint.scwikiKnown(),
        blueprint.scwikiDeletedAt(),
        null);
  }
}
