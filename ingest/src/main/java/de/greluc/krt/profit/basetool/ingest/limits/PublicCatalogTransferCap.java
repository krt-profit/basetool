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

package de.greluc.krt.profit.basetool.ingest.limits;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.edge.ClientNetworks;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogPseudonyms;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The daily transfer cap of the public catalogue (REQ-CATX-017): a network may fetch {@link
 * ExchangePublicCatalogProperties#transfersPerDay()} entry points per domain and UTC day, a
 * transfer being an entry point answered {@code 200}. The count is kept in Redis under the
 * network's day pseudonym until one hour past the end of its UTC day; when Redis cannot count, the
 * transfer is refused.
 */
@Component
public class PublicCatalogTransferCap {

  /** How long past the end of its UTC day a counter lives. */
  static final Duration GRACE = Duration.ofHours(1);

  /** The {@code Retry-After} of a transfer refused because the counter is unreachable. */
  public static final long UNAVAILABLE_RETRY_AFTER_SECONDS = 30;

  private final ExchangeQuotas quotas;
  private final PublicCatalogPseudonyms pseudonyms;
  private final ExchangePublicCatalogProperties properties;
  private final Clock clock;

  /**
   * Creates the cap on the system clock.
   *
   * @param quotas counts the transfers in Redis
   * @param pseudonyms computes the network's day pseudonym
   * @param properties the cap
   */
  @Autowired
  public PublicCatalogTransferCap(
      @NotNull ExchangeQuotas quotas,
      @NotNull PublicCatalogPseudonyms pseudonyms,
      @NotNull ExchangePublicCatalogProperties properties) {
    this(quotas, pseudonyms, properties, Clock.systemUTC());
  }

  /**
   * Creates the cap on the given clock.
   *
   * @param quotas counts the transfers in Redis
   * @param pseudonyms computes the network's day pseudonym
   * @param properties the cap
   * @param clock the time source
   */
  PublicCatalogTransferCap(
      @NotNull ExchangeQuotas quotas,
      @NotNull PublicCatalogPseudonyms pseudonyms,
      @NotNull ExchangePublicCatalogProperties properties,
      @NotNull Clock clock) {
    this.quotas = quotas;
    this.pseudonyms = pseudonyms;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Counts one transfer of a domain's entry point to a network and decides whether it may go out.
   *
   * @param remoteAddress the remote address Tomcat resolved, reduced to its network here
   * @param domain the catalogue domain
   * @return the verdict, with the {@code Retry-After} of a refusal
   */
  public @NotNull Admission admit(@NotNull String remoteAddress, @NotNull String domain) {
    Instant now = clock.instant();
    LocalDate day = LocalDate.ofInstant(now, ZoneOffset.UTC);
    Instant tomorrow = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    long count;
    try {
      count =
          quotas.countPublicTransfer(
              PublicCatalogPseudonyms.DAY.format(day),
              domain,
              pseudonyms.of(day, ClientNetworks.of(remoteAddress)),
              Duration.between(now, tomorrow.plus(GRACE)));
    } catch (ExchangeUnavailableException _) {
      return new Admission(Verdict.UNAVAILABLE, UNAVAILABLE_RETRY_AFTER_SECONDS);
    }
    if (count > properties.transfersPerDay()) {
      long untilTomorrow = Math.max(1L, Duration.between(now, tomorrow).toSeconds());
      return new Admission(Verdict.EXHAUSTED, untilTomorrow);
    }
    return new Admission(Verdict.ADMITTED, 0);
  }

  /** What the cap decided about one transfer. */
  public enum Verdict {

    /** The transfer may go out. */
    ADMITTED,

    /** The network spent its transfers of the day: {@code 429 QUOTA_EXCEEDED}. */
    EXHAUSTED,

    /** Redis cannot count: {@code 503 SERVICE_UNAVAILABLE}. */
    UNAVAILABLE
  }

  /**
   * The cap's decision.
   *
   * @param verdict the verdict
   * @param retryAfterSeconds the {@code Retry-After} of a refusal, {@code 0} when admitted
   */
  public record Admission(@NotNull Verdict verdict, long retryAfterSeconds) {}
}
