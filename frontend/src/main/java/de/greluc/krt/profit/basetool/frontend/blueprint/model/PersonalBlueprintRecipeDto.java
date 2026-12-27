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

package de.greluc.krt.profit.basetool.frontend.blueprint.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code PersonalBlueprintRecipeResponse}: the SC Wiki recipe of one
 * owned blueprint's product, for the "Zutaten &amp; Stats" detail of the blueprint view.
 *
 * @param productName canonical display name of the product
 * @param variantCount number of recipe variants collapsing into the product
 * @param requirementGroups the representative recipe's build slots with ingredients + stat
 *     modifiers
 * @param recipeModifiers the stat modifiers that apply to the whole recipe rather than one slot
 * @param ingredients flat ingredient list used as the fallback when {@code requirementGroups} is
 *     empty
 * @param baseStats the crafted item's stat base values per property key; empty when none is stored
 * @param weaponModes the crafted weapon's base values per fire mode and ammunition in list order;
 *     empty when none is stored
 * @param fireRateAssumptions the assumptions the effect of quality on the weapon's fire rate rests
 *     on, e.g. {@code "SHIP_WEAPON_FIRE_RATE"}; empty when it is evidenced
 * @param miningLaser the crafted mining laser's values, or {@code null} when none is stored
 * @param wikiMetadata source unlock conditions, aspect choices and complete tier evidence
 * @param requiredGroupCount how many of the mandatory option groups one craft fills, {@code null}
 *     when it fills all of them
 */
@DtoMirror
public record PersonalBlueprintRecipeDto(
    String productName,
    int variantCount,
    List<BlueprintRequirementGroupDto> requirementGroups,
    List<BlueprintRequirementModifierDto> recipeModifiers,
    List<BlueprintRequirementIngredientDto> ingredients,
    List<BlueprintStatBaseDto> baseStats,
    List<BlueprintWeaponModeDto> weaponModes,
    List<String> fireRateAssumptions,
    @Nullable BlueprintMiningLaserDto miningLaser,
    @Nullable BlueprintCatalogueMetadata wikiMetadata,
    @Nullable Integer requiredGroupCount) {}
