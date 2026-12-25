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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** Whom a change of the stop overheads is announced to (REQ-TRADE-027). */
class MemberStopOverheadsServiceTest {

  private static final UUID MEMBER = UUID.randomUUID();

  private final MemberStopOverheadsRepository repository =
      mock(MemberStopOverheadsRepository.class);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final MemberStopOverheadsService service =
      new MemberStopOverheadsService(
          repository, BoundProperties.defaults(TradeRouteProperties.class), liveSync);

  @BeforeEach
  void theMemberHasARow() {
    MemberStopOverheads own = new MemberStopOverheads();
    own.setVersion(0L);
    when(repository.findById(MEMBER)).thenReturn(Optional.of(own));
    when(repository.saveAndFlush(any())).then(returnsFirstArg());
  }

  @Test
  void aChangeIsAnnouncedToTheMember() {
    service.replace(MEMBER, change(0));

    verify(liveSync).overheadsChanged(MEMBER);
  }

  @Test
  void neitherAReadNorARefusedChangeIsAnnounced() {
    service.read(MEMBER);
    assertThatThrownBy(() -> service.replace(MEMBER, change(5)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    verifyNoInteractions(liveSync);
  }

  private static StopOverheadsUpdateRequest change(long version) {
    return new StopOverheadsUpdateRequest(version, KindMinutes.NONE, KindMinutes.NONE);
  }
}
