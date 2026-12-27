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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopMinutesReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps each member's own stop overheads and convoy surcharges (REQ-TRADE-014, REQ-TRADE-027). They
 * are personal settings and not audited (REQ-TRADE-175).
 */
@Service
@RequiredArgsConstructor
public class MemberStopOverheadsService implements MemberStopMinutesReader {

  private final MemberStopOverheadsRepository repository;
  private final TradeRouteProperties properties;
  private final TradeRouteLiveSync liveSync;

  /**
   * Reads what a member set.
   *
   * @param memberId the member
   * @return the member's values beside the defaults
   */
  @NotNull
  @Transactional(readOnly = true)
  public StopOverheadsResponse read(@NotNull UUID memberId) {
    Optional<MemberStopOverheads> stored = repository.findById(memberId);
    return response(
        stored.map(MemberStopOverheads::getVersion).orElse(0L),
        stored.map(MemberStopOverheads::getOverheads).orElse(KindMinutes.NONE),
        stored.map(MemberStopOverheads::getSurcharges).orElse(KindMinutes.NONE));
  }

  /**
   * Replaces a member's values and tells the member's open route pages.
   *
   * @param memberId the member
   * @param request the new values and the version they are based on
   * @return the stored values with their new version
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @NotNull
  @Transactional
  public StopOverheadsResponse replace(
      @NotNull UUID memberId, @NotNull StopOverheadsUpdateRequest request) {
    repository.insertIfAbsent(memberId);
    MemberStopOverheads own = repository.findById(memberId).orElseThrow();
    OptimisticLock.check(own.getVersion(), request.version(), MemberStopOverheads.class, memberId);
    own.setOverheads(request.stopOverheads());
    own.setSurcharges(request.convoySurcharges());
    MemberStopOverheads stored = repository.saveAndFlush(own);
    liveSync.overheadsChanged(memberId);
    return response(stored.getVersion(), stored.getOverheads(), stored.getSurcharges());
  }

  /**
   * Returns the times a member's routes are computed with.
   *
   * @param memberId the member
   * @return the member's own values, and the default of every kind without one
   */
  @NotNull
  @Transactional(readOnly = true)
  public RouteStopTimes effective(@NotNull UUID memberId) {
    StopOverheadsResponse own = read(memberId);
    return withDefaults(new RouteStopTimes(own.stopOverheads(), own.convoySurcharges()));
  }

  /**
   * Fills the kinds some times leave out with the defaults.
   *
   * @param times the times
   * @return a value for every kind
   */
  @NotNull
  public RouteStopTimes withDefaults(@NotNull RouteStopTimes times) {
    RouteTimeSettings defaults = properties.time();
    return new RouteStopTimes(
        times.stopOverheads().orElse(defaults.stopOverhead().minutes()),
        times.convoySurcharges().orElse(defaults.convoySurcharge().minutes()));
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public MemberStopMinutes minutesOf(@NotNull UUID memberId) {
    StopOverheadsResponse own = read(memberId);
    return new MemberStopMinutes(
        own.version(),
        own.stopOverheads().orElse(own.defaultStopOverheads()).byKind(),
        own.convoySurcharges().orElse(own.defaultConvoySurcharges()).byKind());
  }

  @NotNull
  private StopOverheadsResponse response(
      long version, @NotNull KindMinutes overheads, @NotNull KindMinutes surcharges) {
    RouteTimeSettings defaults = properties.time();
    return new StopOverheadsResponse(
        version,
        overheads,
        surcharges,
        defaults.stopOverhead().minutes(),
        defaults.convoySurcharge().minutes());
  }
}
