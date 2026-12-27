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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend fire-mode entry: a crafted weapon's base values for one fire mode
 * and ammunition before ingredient quality applies (REQ-P4K-030, ADR-0449).
 *
 * @param modeIndex the fire mode's slot, from 0
 * @param modeKind the mode's kind, e.g. {@code "RAPID"}, {@code "CHARGED"} or {@code "GATHERING"}
 * @param ammunitionRole {@code "PRIMARY"} or {@code "SECONDARY"}, or {@code null} without a role
 * @param pellets the projectiles per discharge, or {@code null} when not stated
 * @param damagePerPellet the damage of one projectile, or {@code null} when not stated
 * @param fireRate the discharges per minute, or {@code null} when not stated
 * @param damagePerSecond the damage per second of a beam, or {@code null} when not stated
 * @param fullDamageRange the distance in metres up to which a beam deals its full damage, or {@code
 *     null} when not stated
 * @param zeroDamageRange the distance in metres from which a beam deals no damage, or {@code null}
 *     when not stated
 * @param healthRepairRate a salvage or repair beam's highest health repair rate, or {@code null}
 *     when not stated
 * @param damageMapRepairRate a salvage or repair beam's highest damage-map repair rate, or {@code
 *     null} when not stated
 * @param materialEfficiency a salvage or repair beam's material efficiency, or {@code null} when
 *     not stated
 * @param healingDoseRate a healing beam's dose rate in thousandths of an SCU per second, or {@code
 *     null} when not stated
 * @param collectionRate a gathering beam's collection rate, or {@code null} when not stated
 * @param flightDistance the metres a projectile flies before it expires, or {@code null} when not
 *     stated
 * @param alpha the damage of one discharge, or {@code null} for a mode without one
 * @param nominalDps the theoretical damage per second, that of all steps for a sequence, or {@code
 *     null} for a mode without one
 * @param nominalDpsAssumptions the assumptions it rests on, e.g. {@code "SEQUENCE_TIMING"}; empty
 *     when it is evidenced
 */
@DtoMirror
public record BlueprintWeaponModeDto(
    int modeIndex,
    @BackendEnumAsString String modeKind,
    @Nullable @BackendEnumAsString String ammunitionRole,
    @Nullable Integer pellets,
    @Nullable Double damagePerPellet,
    @Nullable Double fireRate,
    @Nullable Double damagePerSecond,
    @Nullable Double fullDamageRange,
    @Nullable Double zeroDamageRange,
    @Nullable Double healthRepairRate,
    @Nullable Double damageMapRepairRate,
    @Nullable Double materialEfficiency,
    @Nullable Double healingDoseRate,
    @Nullable Double collectionRate,
    @Nullable Double flightDistance,
    @Nullable Double alpha,
    @Nullable Double nominalDps,
    List<String> nominalDpsAssumptions) {}
