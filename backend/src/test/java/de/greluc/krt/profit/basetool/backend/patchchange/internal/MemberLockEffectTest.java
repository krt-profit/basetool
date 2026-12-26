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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPatchReset;
import de.greluc.krt.profit.basetool.backend.patchchange.api.WipeGroup;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Which members' loaner locks a patch change takes before its first ship (REQ-PATCH-065). */
@ExtendWith(MockitoExtension.class)
class MemberLockEffectTest {

  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final UUID WIPED = UUID.randomUUID();
  private static final UUID BOTH = UUID.randomUUID();
  private static final UUID MARKED = UUID.randomUUID();

  @Mock private ShipPatchWipe ships;
  @Mock private LoadoutPatchReset loadouts;
  @InjectMocks private MemberLockEffect effect;

  @Test
  void theMembersOfTheWipeAndTheReset_areLockedTogether() {
    when(ships.ownersToWipe(LIVE_AT)).thenReturn(Set.of(WIPED, BOTH));
    when(loadouts.membersToReset(LIVE_AT)).thenReturn(Set.of(BOTH, MARKED));

    assertThat(effect.apply(run(Set.of(WipeGroup.IN_GAME_SHIPS), true)))
        .isEqualTo(PatchCounts.none());

    verify(ships).lockMembers(Set.of(WIPED, BOTH, MARKED));
  }

  @Test
  void aResetAlone_locksOnlyTheMembersWithAMark() {
    when(loadouts.membersToReset(LIVE_AT)).thenReturn(Set.of(MARKED));

    effect.apply(run(Set.of(), true));

    verify(ships).lockMembers(Set.of(MARKED));
    verifyNoMoreInteractions(ships);
  }

  @Test
  void aPatchChangeThatTouchesNeitherShipsNorMarks_locksNobody() {
    effect.apply(run(Set.of(), false));

    verifyNoInteractions(ships, loadouts);
  }

  @Test
  void withoutAMemberToTouch_noLockIsTaken() {
    when(loadouts.membersToReset(LIVE_AT)).thenReturn(Set.of());

    effect.apply(run(Set.of(), true));

    verifyNoInteractions(ships);
  }

  @Test
  void thePreview_countsAndLocksNothing() {
    PatchChangePlan plan = run(Set.of(WipeGroup.IN_GAME_SHIPS), true).plan();

    assertThat(effect.preview(plan)).isEqualTo(PatchCounts.none());

    verifyNoInteractions(ships, loadouts);
  }

  private static @NotNull PatchChangeRun run(@NotNull Set<WipeGroup> groups, boolean reset) {
    return new PatchChangeRun(
        UUID.randomUUID(),
        "0.1",
        new PatchChangePlan(
            LIVE_AT, new PatchChangeOptions(groups, false, false, false, false, reset)));
  }
}
