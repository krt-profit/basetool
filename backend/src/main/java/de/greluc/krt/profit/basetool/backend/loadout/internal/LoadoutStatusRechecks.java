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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Clock;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

/**
 * Names the loadouts a member saved after a catalogue change judged them and before it committed,
 * and refreshes their owners' pages (REQ-LXCH-003). Such a save was read against the catalogue
 * before the change. The change notes in its own transaction what it judged; the comparison runs
 * after the commit in a transaction of its own, so a failure is logged, leaves the change alone and
 * leaves the note for {@link LoadoutStatusRecheckTask}.
 */
@Component
@RequiredArgsConstructor
class LoadoutStatusRechecks {

  private final LoadoutStatusRecheckRepository rechecks;
  private final LoadoutRepository loadouts;
  private final LoadoutStatusAnnouncer announcer;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;
  private final Clock clock = Clock.systemUTC();

  /**
   * Notes what the caller's catalogue change judged.
   *
   * @param judged the loadouts the change saw
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void note(@NotNull LoadoutsJudged judged) {
    UUID id = UUID.randomUUID();
    rechecks.note(id, objectMapper.writeValueAsString(judged), clock.instant());
    eventPublisher.publishEvent(new LoadoutStatusRecheckNoted(id));
  }

  /**
   * Compares right after the change's commit.
   *
   * @param noted the change's recheck
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void changeCommitted(@NotNull LoadoutStatusRecheckNoted noted) {
    compare(noted.recheckId());
  }

  /**
   * Compares the loadouts with what a change judged, announces the ones that differ and removes the
   * recheck, in one transaction.
   *
   * @param recheckId the recheck
   * @return whether this call did it; not so when it is done or another instance is at it
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean settle(@NotNull UUID recheckId) {
    return compare(recheckId);
  }

  private boolean compare(@NotNull UUID recheckId) {
    Optional<String> claimed = rechecks.claim(recheckId);
    if (claimed.isEmpty()) {
      return false;
    }
    LoadoutsJudged judged = objectMapper.readValue(claimed.get(), LoadoutsJudged.class);
    Collection<LoadoutHeader> concerned =
        judged.itemIds() == null
            ? loadouts.findHeaders()
            : loadouts.findHeadersNamingAny(judged.itemIds());
    announcer.announceToOwners(
        concerned.stream()
            .filter(loadout ->
                !Objects.equals(
                    judged.equipmentVersions().get(loadout.loadoutId()),
                    loadout.equipmentVersion()))
            .toList());
    rechecks.remove(recheckId);
    return true;
  }
}
