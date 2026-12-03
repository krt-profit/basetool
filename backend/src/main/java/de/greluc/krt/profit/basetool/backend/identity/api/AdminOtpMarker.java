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

package de.greluc.krt.profit.basetool.backend.identity.api;

/**
 * Keeps the Keycloak realm role that conditions the admin OTP in step with the Basetool's Admin
 * holders (REQ-SEC-082): every holder of the Basetool's Admin carries it, and a member loses it
 * with the Basetool's Admin.
 */
public interface AdminOtpMarker {

  /**
   * Maps the marker to every Admin holder that lacks it; a failure is logged and counted, never
   * thrown. Other holders of the marker are not looked for, because listing a realm role's holders
   * needs {@code view-realm} (ADR-0355).
   */
  void reconcileAll();
}
