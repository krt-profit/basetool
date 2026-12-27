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

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The exchange's default limits (REQ-XCH-023, REQ-CATX-014); a registry client's {@code
 * requestsPerMinute}, {@code writesPerDay} and catalogue limits override the matching defaults.
 *
 * @param memberPerMinute requests per minute per client and member
 * @param clientPerMinute requests per minute per client, over all its members
 * @param writesPerDay write requests per UTC day per client and member
 * @param accountChecksPerHour account checks per hour per client and member
 * @param trackedBuckets the most in-process buckets kept, least recently used first out
 * @param dpopProofsPerMember the most live DPoP proofs one member may hold in the replay cache of
 *     one path scope
 * @param dpopProofsTotal the most live DPoP proofs the replay cache of one path scope holds
 * @param catalogMemberPerMinute catalogue requests per minute per client and member
 * @param catalogClientPerMinute catalogue requests per minute per client, over all its members, at
 *     least {@code catalogMemberPerMinute}
 * @param catalogTransfersPerDay catalogue transfers per UTC day per client, member and domain
 * @param catalogResolveRefsPerTransfer the references of a {@code resolve} that count as one
 *     catalogue transfer
 * @param tradeRouteJobsPerDay how many trade-route jobs a client may start for a member in a UTC
 *     day (REQ-TXCH-009)
 */
@Validated
@ConfigurationProperties(prefix = "app.exchange.limits")
public record ExchangeLimitProperties(
    @Min(1) @DefaultValue("120") int memberPerMinute,
    @Min(1) @DefaultValue("1200") int clientPerMinute,
    @Min(1) @DefaultValue("500") int writesPerDay,
    @Min(1) @DefaultValue("10") int accountChecksPerHour,
    @Min(100) @DefaultValue("50000") int trackedBuckets,
    @Min(1) @DefaultValue("600") int dpopProofsPerMember,
    @Min(1000) @DefaultValue("100000") int dpopProofsTotal,
    @Min(1) @DefaultValue("60") int catalogMemberPerMinute,
    @Min(1) @DefaultValue("600") int catalogClientPerMinute,
    @Min(1) @DefaultValue("10") int catalogTransfersPerDay,
    @Min(1) @Max(500) @DefaultValue("500") int catalogResolveRefsPerTransfer,
    @Min(1) @Max(5000) @DefaultValue("300") int tradeRouteJobsPerDay) {

  /**
   * Tells whether one member's catalogue budget fits inside its client's.
   *
   * @return {@code true} when {@code catalogMemberPerMinute} is at most {@code
   *     catalogClientPerMinute}
   */
  @AssertTrue(message = "catalog-member-per-minute must not exceed catalog-client-per-minute")
  public boolean isCatalogMemberWithinClient() {
    return catalogMemberPerMinute <= catalogClientPerMinute;
  }
}
