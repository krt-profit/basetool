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

import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporterBuilder;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.otlp.OtlpHttpSpanExporterBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Lets the OTLP/HTTP span exporter offer {@link InternalTls#PROTOCOL} alone (REQ-SEC-093).
 *
 * <p>Boot's exporter takes the key and trust of its SSL bundle and refuses a bundle that specifies
 * options, so the protocol is set on the exporter itself. An {@code http} endpoint ignores it.
 */
@AutoConfiguration
@ConditionalOnClass({
  OtlpHttpSpanExporterBuilder.class,
  OtlpHttpSpanExporterBuilderCustomizer.class
})
public class OtlpExportTlsConfiguration {

  /**
   * Builds the customizer that restricts the exporter's TLS versions to TLS 1.3.
   *
   * @return the customizer Boot applies to the exporter's builder after its SSL bundle
   */
  @Bean
  public @NotNull OtlpHttpSpanExporterBuilderCustomizer internalTlsOtlpHttpSpanExporter() {
    return builder -> builder.setEnabledProtocols(List.of(InternalTls.PROTOCOL));
  }
}
