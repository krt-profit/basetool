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

package de.greluc.krt.profit.basetool.testsupport.tracing;

import de.greluc.krt.profit.basetool.testsupport.profile.ProductionProfile;
import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import de.greluc.krt.profit.basetool.tls.InternalTls;
import de.greluc.krt.profit.basetool.tls.OtlpExportTlsConfiguration;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.otlp.OtlpTracingAutoConfiguration;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;

/**
 * Builds an application's OTLP span exporter the way its shipped {@code prod} profile wires it,
 * sends a span through it, and checks the transport the collector saw (REQ-OBS-009, REQ-SEC-093).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OtlpExportProbe {

  /** The path of the OTLP/HTTP span export. */
  public static final String TRACES_PATH = "/v1/traces";

  /** Boot's auto-configurations that build the OTLP span exporter from properties. */
  public static final AutoConfigurations BOOT_EXPORT =
      AutoConfigurations.of(
          SslAutoConfiguration.class,
          OpenTelemetrySdkAutoConfiguration.class,
          OpenTelemetryTracingAutoConfiguration.class,
          OtlpTracingAutoConfiguration.class);

  /** The auto-configuration of {@code tls-support} every application adds to Boot's exporter. */
  public static final AutoConfigurations INTERNAL_TLS =
      AutoConfigurations.of(OtlpExportTlsConfiguration.class);

  /** The property that names the exporter's SSL bundle. */
  private static final String BUNDLE_PROPERTY =
      "management.opentelemetry.tracing.export.otlp.ssl.bundle";

  /** The HTTP version every internal HTTP hop speaks. */
  private static final String HTTP_2 = "HTTP/2.0";

  /** How long one export may take, in seconds. */
  private static final long EXPORT_TIMEOUT_SECONDS = 10;

  /**
   * Builds a runner that reads the application's own configuration files with the {@code prod}
   * profile active and {@code MONITORING_TRACING_ENABLED=true}, the internal key and trust being
   * the service's test material.
   *
   * @param service the service whose test leaf the application presents
   * @param endpoint the export endpoint, {@value #TRACES_PATH} on the collector
   * @return the runner, open to further settings
   */
  public static @NotNull ApplicationContextRunner productionProfile(
      @NotNull String service, @NotNull URI endpoint) {
    return new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(BOOT_EXPORT)
        .withConfiguration(INTERNAL_TLS)
        .withPropertyValues(
            "spring.profiles.active=prod",
            "MONITORING_TRACING_ENABLED=true",
            "MONITORING_OTLP_ENDPOINT=" + endpoint,
            "SERVER_SSL_KEY_STORE=" + TestTlsMaterial.keystore(service).toUri(),
            "SERVER_SSL_KEY_STORE_PASSWORD=" + TestTlsMaterial.PASSWORD,
            "INTERNAL_TLS_TRUSTSTORE=" + TestTlsMaterial.truststore().toUri(),
            "INTERNAL_TLS_TRUSTSTORE_PASSWORD=" + TestTlsMaterial.PASSWORD);
  }

  /**
   * Returns the setting that gives the {@code prod} profile's export bundle a TLS option, which
   * Boot's exporter refuses at startup.
   *
   * @return the setting as {@code name=value}
   * @throws IllegalStateException if the {@code prod} profile names no export bundle
   */
  public static @NotNull String bundleOption() {
    String bundle = ProductionProfile.properties(BUNDLE_PROPERTY).get(BUNDLE_PROPERTY);
    return "spring.ssl.bundle.jks." + bundle + ".options.enabled-protocols=" + InternalTls.PROTOCOL;
  }

  /**
   * Exports one finished span through the context's OTLP/HTTP span exporter.
   *
   * @param context the started context
   * @return {@code true} when the collector accepted the span
   * @throws IllegalStateException if the context failed to start or holds no OTLP/HTTP exporter
   */
  public static boolean exportSpan(@NotNull ApplicationContext context) {
    return context
        .getBean(OtlpHttpSpanExporter.class)
        .export(List.of(probeSpan()))
        .join(EXPORT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .isSuccess();
  }

  /**
   * Exports one span and checks that it reached the collector as the only request, posted to
   * {@value #TRACES_PATH} over TLS 1.3 and HTTP/2 with the service's own leaf.
   *
   * @param context the started context
   * @param collector the collector the context exports to, with no request answered yet
   * @param service the service whose leaf the export must present
   * @return one message per deviation; empty when the export held the contract
   * @throws IllegalStateException if the context failed to start or holds no OTLP/HTTP exporter
   */
  public static @NotNull List<String> exportViolations(
      @NotNull ApplicationContext context,
      @NotNull MutualTlsServer collector,
      @NotNull String service) {
    List<String> violations = new ArrayList<>();
    if (!exportSpan(context)) {
      violations.add("the collector did not accept the span");
    }
    List<MutualTlsServer.Received> received = collector.received();
    if (received.size() != 1) {
      violations.add("the collector answered " + received.size() + " requests instead of one");
      return violations;
    }
    MutualTlsServer.Received request = received.getFirst();
    expect(violations, "method", "POST", request.method());
    expect(violations, "path", TRACES_PATH, request.path());
    expect(violations, "TLS version", InternalTls.PROTOCOL, request.tlsProtocol());
    expect(violations, "HTTP version", HTTP_2, request.httpProtocol());
    expect(violations, "client leaf", service, request.clientService());
    return violations;
  }

  private static void expect(
      List<String> violations, String what, String expected, @Nullable String actual) {
    if (!Objects.equals(expected, actual)) {
      violations.add(what + " was " + actual + " instead of " + expected);
    }
  }

  private static SpanData probeSpan() {
    // The SDK records a span only while a processor is registered.
    try (SdkTracerProvider provider =
        SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(SpanExporter.composite()))
            .build()) {
      Span span = provider.get(OtlpExportProbe.class.getName()).spanBuilder("probe").startSpan();
      span.end();
      if (!(span instanceof ReadableSpan readable)) {
        throw new IllegalStateException("the SDK did not record the probe span");
      }
      return readable.toSpanData();
    }
  }
}
