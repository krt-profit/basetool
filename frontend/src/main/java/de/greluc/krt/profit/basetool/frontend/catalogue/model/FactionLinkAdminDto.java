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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code FactionLinkAdminDto}: one P4K faction reputation with its
 * UEX faction link (REQ-P4K-110).
 *
 * @param id the faction reputation
 * @param className the record name
 * @param name the English display name, or {@code null}
 * @param nameDe the German display name, or {@code null}
 * @param lawful whether the faction is lawful, or {@code null} when the record states none
 * @param uexFactionId the linked UEX faction, or {@code null}
 * @param uexFactionName the linked UEX faction's name, or {@code null}
 * @param manual whether an admin set or cleared the link, so the import keeps it
 * @param retired whether the sweep stamped the faction reputation or an admin hid it
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record FactionLinkAdminDto(
    UUID id,
    String className,
    String name,
    String nameDe,
    Boolean lawful,
    UUID uexFactionId,
    String uexFactionName,
    boolean manual,
    boolean retired) {}
