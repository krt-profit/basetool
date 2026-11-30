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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import org.hibernate.cfg.MappingSettings;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fixes the format Hibernate writes and reads for every {@code SqlTypes.JSON} column (REQ-DATA-049,
 * ADR-0417).
 *
 * <p>The mapper is a Jackson 3 {@link JsonMapper} built here without module discovery, so a library
 * joining or leaving the class path cannot change the stored form.
 */
@Configuration
public class JsonColumnFormatConfig {

  /**
   * Hands Hibernate the JSON column mapper as {@value MappingSettings#JSON_FORMAT_MAPPER},
   * replacing its class-path detection.
   *
   * @return the customizer that installs the mapper into the Hibernate properties
   */
  @NotNull
  @Bean
  public HibernatePropertiesCustomizer jsonColumnFormatMapperCustomizer() {
    return properties ->
        properties.put(
            MappingSettings.JSON_FORMAT_MAPPER, new Jackson3JsonFormatMapper(jsonColumnMapper()));
  }

  /**
   * Builds the mapper of the JSON columns.
   *
   * <p>It writes an {@code Instant} as an ISO-8601 UTC string and an enum by its name, reads an
   * {@code Instant} from that string or from decimal epoch seconds, reads an explicit {@code null}
   * primitive as its default and rejects a property the target type does not declare.
   *
   * @return a new mapper with that configuration and no registered modules
   */
  @NotNull
  static JsonMapper jsonColumnMapper() {
    return JsonMapper.builder()
        .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
        .enable(DateTimeFeature.READ_DATE_TIMESTAMPS_AS_NANOSECONDS)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING, EnumFeature.READ_ENUMS_USING_TO_STRING)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();
  }
}
