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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCatalogueMetadata;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintMiningLaserDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementIngredientDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifierDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * SC Wiki recipe graph of one owned blueprint's product, for the Personal Inventory blueprint view.
 *
 * <p>The graph is that of one representative recipe; {@link #variantCount} tells how many recipe
 * variants share the product.
 *
 * @param productName canonical display name of the product
 * @param variantCount number of recipe variants of the product; 0 when unresolved
 * @param requirementGroups the representative recipe's build slots with ingredients and per-quality
 *     stat modifiers; may be empty
 * @param recipeModifiers the representative recipe's stat modifiers that apply to the whole recipe
 *     rather than one slot; they set no slot's quality floor (REQ-P4K-027); may be empty
 * @param ingredients flat ingredient list, used when {@link #requirementGroups} is empty
 * @param baseStats the crafted item's stat base values per property key (REQ-INV-069); empty when
 *     none is stored
 * @param weaponModes the crafted weapon's base values per fire mode and ammunition in list order
 *     (REQ-P4K-030); empty when none is stored
 * @param fireRateAssumptions the assumptions the effect of quality on the weapon's fire rate rests
 *     on (REQ-LCALC-001), empty when it is evidenced
 * @param miningLaser the crafted mining laser's values (REQ-P4K-105), or {@code null} when none is
 *     stored
 * @param wikiMetadata source unlock conditions and complete tier evidence
 * @param requiredGroupCount how many of the mandatory option groups one craft fills, {@code null}
 *     when it fills all of them (REQ-INV-074)
 */
public record PersonalBlueprintRecipeResponse(
    String productName,
    int variantCount,
    List<BlueprintRequirementGroupDto> requirementGroups,
    List<BlueprintRequirementModifierDto> recipeModifiers,
    List<BlueprintRequirementIngredientDto> ingredients,
    List<BlueprintStatBaseDto> baseStats,
    List<BlueprintWeaponModeDto> weaponModes,
    List<ValueAssumption> fireRateAssumptions,
    @Nullable BlueprintMiningLaserDto miningLaser,
    @Nullable BlueprintCatalogueMetadata wikiMetadata,
    @Nullable Integer requiredGroupCount) {}
