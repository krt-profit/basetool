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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How the backend treats its schema at startup (prefix {@code app.database}, fed by {@code
 * APP_DATABASE_MIGRATION_MODE}; REQ-DATA-051).
 *
 * @param migrationMode {@code migrate} where the backend's login owns the schema, as under {@code
 *     bootRun} and in the test profile; {@code validate} where the one-shot migration step migrated
 *     it and the backend logs in as the runtime role; {@code migrate} when unset, and a value that
 *     names no mode fails the startup
 */
@Validated
@ConfigurationProperties(prefix = "app.database")
public record DatabaseMigrationProperties(
    @DefaultValue("migrate") @NotNull DatabaseMigrationMode migrationMode) {}
