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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The stored recipe of one blueprint for the exchange catalogue (REQ-CATX-018): its requirement
 * groups with their modifiers and ingredients and the recipe-wide modifiers, without game texts.
 *
 * @param requiredGroupCount how many mandatory groups one craft fills, {@code null} for all
 * @param modifiers the recipe-wide modifiers, in recipe order
 * @param groups the requirement groups, in recipe order
 */
public record CatalogueBlueprintRecipeFacts(
    @Nullable Integer requiredGroupCount,
    @NotNull @Unmodifiable List<Modifier> modifiers,
    @NotNull @Unmodifiable List<Group> groups) {

  /** Copies the lists. */
  public CatalogueBlueprintRecipeFacts {
    modifiers = List.copyOf(modifiers);
    groups = List.copyOf(groups);
  }

  /**
   * One requirement group.
   *
   * @param key the group's key, e.g. {@code CASING}, or {@code null}
   * @param optional whether the group is an optional cost
   * @param requiredCount how many of its ingredients a craft fills, or {@code null}
   * @param modifiers its modifiers, in recipe order
   * @param ingredients its ingredients, in recipe order
   */
  public record Group(
      @Nullable String key,
      boolean optional,
      @Nullable Integer requiredCount,
      @NotNull @Unmodifiable List<Modifier> modifiers,
      @NotNull @Unmodifiable List<Ingredient> ingredients) {

    /** Copies the lists. */
    public Group {
      modifiers = List.copyOf(modifiers);
      ingredients = List.copyOf(ingredients);
    }
  }

  /**
   * One stat modifier.
   *
   * @param propertyGuid the {@code gameplayProperties} GUID, or {@code null}
   * @param propertyKey the stat key, e.g. {@code weapon_damage}, or {@code null}
   * @param valueKind whether the values are factors or summands, or {@code null}
   * @param qualityMin the lowest quality, or {@code null}
   * @param qualityMax the highest quality, or {@code null}
   * @param atMinQuality the value at the lowest quality, or {@code null}
   * @param atMaxQuality the value at the highest quality, or {@code null}
   * @param segments the value ranges of a modifier with several, else empty
   */
  public record Modifier(
      @Nullable UUID propertyGuid,
      @Nullable String propertyKey,
      @Nullable BlueprintModifierValueKind valueKind,
      @Nullable Double qualityMin,
      @Nullable Double qualityMax,
      @Nullable Double atMinQuality,
      @Nullable Double atMaxQuality,
      @NotNull @Unmodifiable List<Segment> segments) {

    /** Copies the segments. */
    public Modifier {
      segments = List.copyOf(segments);
    }
  }

  /**
   * One value range of a modifier.
   *
   * @param qualityMin the range's start quality, or {@code null}
   * @param qualityMax the range's end quality, or {@code null}
   * @param atStart the value at the start, or {@code null}
   * @param atEnd the value at the end, or {@code null}
   */
  public record Segment(
      @Nullable Double qualityMin,
      @Nullable Double qualityMax,
      @Nullable Double atStart,
      @Nullable Double atEnd) {}

  /**
   * One ingredient: a commodity in SCU or an item in units.
   *
   * @param kind resource or item
   * @param resourceGuid the {@code ResourceType} GUID of a resource, or {@code null}
   * @param itemGuid the entity GUID of an item, or {@code null}
   * @param commodityId the id of the commodity the ingredient resolved to, or {@code null}
   * @param itemId the id of the item the ingredient resolved to, or {@code null}
   * @param quantityScu the SCU of a resource, or {@code null}
   * @param quantityUnits the units of an item, or {@code null}
   * @param minQuality the minimum quality, or {@code null}
   */
  public record Ingredient(
      @NotNull BlueprintIngredientKind kind,
      @Nullable UUID resourceGuid,
      @Nullable UUID itemGuid,
      @Nullable UUID commodityId,
      @Nullable UUID itemId,
      @Nullable Double quantityScu,
      @Nullable Integer quantityUnits,
      @Nullable Integer minQuality) {}

  /**
   * One dismantle return.
   *
   * @param resourceGuid the {@code ResourceType} GUID, or {@code null}
   * @param commodityId the id of the commodity the return resolved to, or {@code null}
   * @param quantityScu the SCU returned, or {@code null}
   */
  public record Return(
      @Nullable UUID resourceGuid, @Nullable UUID commodityId, @Nullable Double quantityScu) {}
}
