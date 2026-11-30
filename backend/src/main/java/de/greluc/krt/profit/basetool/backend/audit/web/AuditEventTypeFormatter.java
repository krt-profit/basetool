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

package de.greluc.krt.profit.basetool.backend.audit.web;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.springframework.format.Formatter;
import org.springframework.stereotype.Component;

/**
 * Binds a request parameter to an {@link AuditEventType} by its name (ADR-0430). Spring hands a
 * blank value to no parser and binds it as absent, so an empty {@code eventType} filters on
 * nothing.
 */
@Component
public class AuditEventTypeFormatter implements Formatter<AuditEventType> {

  /**
   * Resolves the event type a non-blank parameter names.
   *
   * @param text the parameter value
   * @param locale the request locale; names are not localised
   * @return the event type of the trimmed name
   * @throws IllegalArgumentException when no area declares the name
   */
  @Override
  public @NotNull AuditEventType parse(@NotNull String text, Locale locale) {
    return AuditEventType.valueOf(text.trim());
  }

  /**
   * Writes the event type's name.
   *
   * @param type the event type
   * @param locale the request locale; names are not localised
   * @return the event type's name
   */
  @Override
  public @NotNull String print(@NotNull AuditEventType type, Locale locale) {
    return type.name();
  }
}
