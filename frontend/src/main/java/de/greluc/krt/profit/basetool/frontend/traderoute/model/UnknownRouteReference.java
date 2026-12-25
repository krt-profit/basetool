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
 * Frontend mirror of the backend {@code UnknownRouteReference}: the first id of a request that
 * names nothing the member may use (REQ-TXCH-004). The lists of a request are sets, so the pointer
 * of a listed id names its list; a channel that needs its position finds it by the id in the body
 * it received.
 *
 * @param pointer the JSON Pointer of the value or list in the {@code RouteRequest} that holds the
 *     id
 * @param id the id
 */
@DtoMirror
public record UnknownRouteReference(String pointer, UUID id) {}
