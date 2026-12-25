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

import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A scheduled job that keeps the data of the route tool current, with its last run.
 *
 * @param job the job's name in the metrics
 * @param intervalSeconds the pause between two runs, or 0 for a job without a next run
 * @param enabled whether this installation runs it
 * @param lastStartedAt when its last run started, or {@code null} before the first one
 * @param lastFinishedAt when its last run finished, or {@code null} while it runs or before the
 *     first one
 * @param lastResult how the last run ended, or {@code null} before the first one
 * @param items the rows the last run stored, or for a cleanup deleted
 */
public record TradeDataJob(
    @NotNull String job,
    long intervalSeconds,
    boolean enabled,
    @Nullable Instant lastStartedAt,
    @Nullable Instant lastFinishedAt,
    @Nullable String lastResult,
    long items) {}
