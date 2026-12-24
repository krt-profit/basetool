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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

/**
 * The boxes an admin ticks in the apply dialog of a finished P4K preview, sent to the backend as
 * the APPLY's query parameters.
 *
 * @param createItemsAndShips whether the run creates playable items and ships that match no row
 * @param overrideMassGuard whether the mass guard releases what the applied preview named as held
 *     (REQ-P4K-012)
 * @param overrideAppliedBuild whether the run applies the newest applied run's Build again
 *     (REQ-P4K-107)
 */
public record P4kApplyChoices(
    boolean createItemsAndShips, boolean overrideMassGuard, boolean overrideAppliedBuild) {}
