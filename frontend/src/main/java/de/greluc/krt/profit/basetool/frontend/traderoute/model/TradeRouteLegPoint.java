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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteLegPoint}: a point a leg passes.
 *
 * @param starmapObjectId the object of the starmap, or {@code null} when none the member may see
 *     stands there (REQ-TRADE-189)
 * @param name the object's English name; without an object that of the terminal or the gateway
 *     missing there, or {@code null} for a point nothing names
 * @param nameDe the object's German name, or {@code null} without one
 */
@DtoMirror
public record TradeRouteLegPoint(UUID starmapObjectId, String name, String nameDe) {}
