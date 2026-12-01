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
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import org.jetbrains.annotations.NotNull;
import org.springdoc.core.customizers.ParameterCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Documents every {@link AuditEventType} property and parameter as one string enum of the names of
 * all areas (ADR-0430), the schema the frontend's audit viewer and DTO contract tests read.
 */
@Configuration
public class AuditEventTypeOpenApi {

  static {
    SpringDocUtils.getConfig().replaceWithSchema(AuditEventType.class, schema());
  }

  /**
   * Returns the customizer that gives an {@link AuditEventType} request parameter the string enum;
   * SpringDoc documents a parameter it can bind from a string through a formatter as a plain
   * string.
   *
   * @return the parameter customizer
   */
  @Bean
  public ParameterCustomizer auditEventTypeParameterCustomizer() {
    return (parameter, methodParameter) -> {
      if (AuditEventType.class.equals(methodParameter.getParameterType())) {
        parameter.setSchema(schema());
      }
      return parameter;
    };
  }

  /**
   * Builds the schema: a string restricted to every event type's name, ordered as {@link
   * AuditEventType#values()}.
   *
   * @return the string enum schema
   */
  static @NotNull Schema<String> schema() {
    return new StringSchema()
        ._enum(AuditEventType.values().stream().map(AuditEventType::name).toList());
  }
}
