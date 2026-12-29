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

package de.greluc.krt.profit.basetool.ingest.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.hibernate.validator.constraints.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Fail-fast configuration of the ingest gateway ({@code app.ingest}), validated at startup
 * (REQ-INGEST-001/-003/-005).
 *
 * @param backendBaseUrl internal base URL of the backend the gateway forwards to
 * @param frontendBaseUrl public frontend base URL used to build the URL a staged draft or change
 *     set opens at
 * @param publicBaseUrl the gateway's external origin, used only as the DPoP {@code htu} comparison
 *     target (ADR-0129); blank keeps the request-derived target
 * @param refineryPath frontend path of the pre-filled refinery form; {@code ?handoff=<id>} is
 *     appended (REQ-INGEST-004)
 * @param blueprintPath frontend path of the pre-filled blueprint import preview; {@code
 *     ?handoff=<id>} is appended (REQ-INGEST-004)
 * @param handoffTtl lifetime of a single-use staged handoff entry in Redis (REQ-INGEST-003)
 * @param maxPayloadBytes upper bound on an accepted ingest payload, in bytes (REQ-INGEST-005)
 * @param maxHandoffBytes maximum size of a draft in shared Redis, including its wrapper, in bytes
 * @param verifyBackendHostname whether the backend relay also verifies the certificate's host name
 *     on top of the pinned chain (REQ-SEC-070, ADR-0211); on by default, ignored under {@code
 *     dev}/{@code test}
 */
@Validated
@ConfigurationProperties(prefix = "app.ingest")
public record IngestProperties(
    @NotBlank @URL String backendBaseUrl,
    @NotBlank @URL String frontendBaseUrl,
    @DefaultValue("") String publicBaseUrl,
    @NotBlank @DefaultValue("/refinery-orders/create") String refineryPath,
    @NotBlank @DefaultValue("/personal-inventory/blueprints") String blueprintPath,
    @NotNull @DefaultValue("PT30M") Duration handoffTtl,
    @Min(1024) @DefaultValue("2097152") long maxPayloadBytes,
    @Min(1024) @DefaultValue("262144") long maxHandoffBytes,
    @DefaultValue("true") boolean verifyBackendHostname) {

  private static final Duration MASS_CHANGE_LIMIT = Duration.ofMinutes(30);

  /**
   * Bounds a pending confirmation by the staging window (REQ-XCH-021).
   *
   * @return the shorter of the configured handoff lifetime and the confirmation window
   */
  public Duration massChangeTtl() {
    return handoffTtl.compareTo(MASS_CHANGE_LIMIT) < 0 ? handoffTtl : MASS_CHANGE_LIMIT;
  }

  /**
   * Computes the absolute Redis deadline for an unopened confirmation, at millisecond precision.
   *
   * @param stagedAt the gateway's staging time
   * @return the first instant the handoff is no longer available
   */
  public @org.jetbrains.annotations.NotNull Instant massChangeDeadline(
      @org.jetbrains.annotations.NotNull Instant stagedAt) {
    return stagedAt.plus(massChangeTtl()).truncatedTo(ChronoUnit.MILLIS);
  }

  /**
   * Normalises an absent public origin to empty, the documented "not configured" value, so {@link
   * de.greluc.krt.profit.basetool.ingest.auth.PublicUriDpopAuthenticationConverter} can test it
   * with {@code isBlank()} alone.
   */
  public IngestProperties {
    publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl;
  }
}
