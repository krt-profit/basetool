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

package de.greluc.krt.profit.basetool.backend.mission.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import java.util.UUID;

/**
 * A hangar ship as a mission shows it to every reader, admins included (REQ-SEC-040): its name,
 * insurance, location, fitted mark, org unit and versions stay in the hangar API.
 *
 * @param id the ship's id
 * @param shipType the ship's type
 * @param owner the owning member
 * @param loaner whether the ship is a loaner the system keeps (REQ-HANGAR-035)
 */
public record MissionShipDto(
    UUID id, ShipTypeDto shipType, UserReferenceDto owner, boolean loaner) {}
