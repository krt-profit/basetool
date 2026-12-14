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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGauges;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Samples the number of standings members have recorded and of members who share them (REQ-OBS-011,
 * REQ-REP-005, REQ-REP-008).
 */
@Component
@RequiredArgsConstructor
public class ReputationBusinessGauges implements BusinessGaugeSource {

  private final MemberReputationRepository standings;
  private final MemberReputationSharingRepository sharings;
  private final AtomicLong recorded = new AtomicLong();
  private final AtomicLong sharing = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    BusinessGauges.countGauge(registry, ReputationMetricNames.STANDINGS, recorded);
    BusinessGauges.countGauge(registry, ReputationMetricNames.SHARING_MEMBERS, sharing);
  }

  @Override
  public void sample() {
    recorded.set(standings.count());
    sharing.set(sharings.countByShareGloballyTrue());
  }
}
