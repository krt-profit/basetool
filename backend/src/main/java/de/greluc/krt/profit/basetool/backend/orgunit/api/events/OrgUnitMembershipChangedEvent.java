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

package de.greluc.krt.profit.basetool.backend.orgunit.api.events;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * An account joined or left an org unit (REQ-ORG-033); published inside the writing transaction, so
 * listeners act after it commits.
 *
 * @param userId the account's {@code app_user.id}
 * @param orgUnitId the org unit's id
 */
public record OrgUnitMembershipChangedEvent(@NotNull UUID userId, @NotNull UUID orgUnitId) {}
