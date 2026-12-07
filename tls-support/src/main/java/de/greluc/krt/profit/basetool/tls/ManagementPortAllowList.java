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

package de.greluc.krt.profit.basetool.tls;

import org.jetbrains.annotations.NotNull;

/**
 * Names the allow-list of an application's separate management port (REQ-SEC-093).
 *
 * <p>An application declares one as a bean of its main context; {@link
 * ManagementPortAllowListConfiguration} installs it on the management server's connector. A
 * separate management port without this bean fails to start.
 *
 * @param implementation the port's allow-list, instantiated by Tomcat through its no-argument
 *     constructor
 */
public record ManagementPortAllowList(
    @NotNull Class<? extends ServiceAllowListSslImplementation> implementation) {}
