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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * One entry of a mapped section of scmdb's corrections file.
 *
 * @param section {@link ScmdbSection#BLUEPRINT_RECORD} or {@link ScmdbSection#ENTITY}
 * @param guid the blueprint or entity-class GUID, {@code null} when the key is no GUID
 * @param entryKind scmdb's {@code kind} of a blueprint entry ({@code label}, {@code entity}), or
 *     {@code null}
 * @param slot the blueprint slot a modifier sits in, or {@code null}
 * @param propertyKey the gameplay property a modifier changes, or {@code null}
 * @param expected the values scmdb names as intended, {@code null} when it names none
 * @param note scmdb's explanation, or {@code null}
 */
public record ScmdbEntry(
    @NotNull ScmdbSection section,
    @Nullable UUID guid,
    @Nullable String entryKind,
    @Nullable String slot,
    @Nullable String propertyKey,
    @Nullable JsonNode expected,
    @Nullable String note) {}
