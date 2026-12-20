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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A P4K faction reputation as the admin factions list shows it, with its UEX faction link
 * (REQ-P4K-110).
 *
 * @param id the faction reputation
 * @param className the record name
 * @param name the English display name, or {@code null}
 * @param nameDe the German display name, or {@code null}
 * @param lawful whether the faction is lawful, or {@code null} when the record states none
 * @param uexFactionId the linked UEX faction, or {@code null}
 * @param uexFactionName the linked UEX faction's name, or {@code null}
 * @param manual whether an admin set or cleared the link
 * @param retired whether the sweep stamped the faction reputation or an admin hid it
 */
public record FactionLinkAdminDto(
    @NotNull UUID id,
    @NotNull String className,
    @Nullable String name,
    @Nullable String nameDe,
    @Nullable Boolean lawful,
    @Nullable UUID uexFactionId,
    @Nullable String uexFactionName,
    boolean manual,
    boolean retired) {}
