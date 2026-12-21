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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One perk of a catalogue perk list: the reward a player earns at a standing of a scope
 * (REQ-P4K-090).
 *
 * @param scopeGuid the GUID of the scope, or {@code null}
 * @param standingGuid the GUID of the standing, or {@code null}
 * @param perkType the perk's type as the catalogue writes it, e.g. {@code SPerkParamsItem}
 * @param perkName the perk's own name in the game data
 * @param name the display name, a game text
 * @param description the display description, a game text
 * @param rewardItemGuid the GUID of the item the perk rewards, or {@code null} for none
 * @param origin the strictest origin of the perk's values other than its game texts (REQ-P4K-114)
 */
public record P4kReputationPerk(
    @Nullable String scopeGuid,
    @Nullable String standingGuid,
    @Nullable String perkType,
    @Nullable String perkName,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText description,
    @Nullable String rewardItemGuid,
    @NotNull P4kValueOrigin origin) {}
