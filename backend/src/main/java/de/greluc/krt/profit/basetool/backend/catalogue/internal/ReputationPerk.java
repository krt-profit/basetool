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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * One perk of a {@link ReputationPerkList} (REQ-P4K-090): the reward a player earns at a standing
 * of a scope.
 *
 * @param scopeId the {@link ReputationScope} id, or {@code null} when the catalogue does not list
 *     the scope
 * @param standingId the {@link ReputationStanding} id, or {@code null} when the catalogue does not
 *     list the standing
 * @param perkType the perk's type as the game names it, e.g. {@code SPerkParamsItem}
 * @param perkName the perk's own name in the game data
 * @param name the English display name, a game text, or {@code null}
 * @param nameDe the German display name, a game text, or {@code null}
 * @param description the English display description, a game text, or {@code null}
 * @param descriptionDe the German display description, a game text, or {@code null}
 * @param rewardItemId the {@code game_item} id of the item the perk rewards, or {@code null} for
 *     none or an item the catalogue does not list
 * @param p4kValueOrigin the strictest origin of the perk's values other than its game texts, or
 *     {@code null} while none is attested (REQ-P4K-085)
 */
@Embeddable
public record ReputationPerk(
    @Column(name = "scope_id") @Nullable UUID scopeId,
    @Column(name = "standing_id") @Nullable UUID standingId,
    @Column(name = "perk_type") @Nullable String perkType,
    @Column(name = "perk_name") @Nullable String perkName,
    @Column(name = "name", columnDefinition = "TEXT") @Nullable @GameText String name,
    @Column(name = "name_de", columnDefinition = "TEXT") @Nullable @GameText String nameDe,
    @Column(name = "description", columnDefinition = "TEXT") @Nullable @GameText String description,
    @Column(name = "description_de", columnDefinition = "TEXT") @Nullable @GameText
        String descriptionDe,
    @Column(name = "reward_item_id") @Nullable UUID rewardItemId,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
