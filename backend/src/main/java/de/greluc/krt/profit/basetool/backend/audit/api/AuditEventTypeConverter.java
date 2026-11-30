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

package de.greluc.krt.profit.basetool.backend.audit.api;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.jetbrains.annotations.Nullable;

/** Stores an {@link AuditEventType} in {@code audit_event.event_type} as its name (ADR-0430). */
@Converter
public class AuditEventTypeConverter implements AttributeConverter<AuditEventType, String> {

  /**
   * Writes the event type's name.
   *
   * @param attribute the event type, or {@code null}
   * @return the name, or {@code null}
   */
  @Nullable
  @Override
  public String convertToDatabaseColumn(@Nullable AuditEventType attribute) {
    return attribute == null ? null : attribute.name();
  }

  /**
   * Reads an event type back from its name.
   *
   * @param dbData the stored name, or {@code null}
   * @return the event type, or {@code null}
   * @throws IllegalArgumentException when no area declares the stored name
   */
  @Nullable
  @Override
  public AuditEventType convertToEntityAttribute(@Nullable String dbData) {
    return dbData == null ? null : AuditEventType.valueOf(dbData);
  }
}
