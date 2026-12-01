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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureParticipant.Phase;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The blueprint module's alias part of the account deletion. */
@ExtendWith(MockitoExtension.class)
class BlueprintAliasAuthorUnlinkTest {

  @Mock private BlueprintExternalAliasRepository aliasRepository;

  @Mock private BlueprintAliasReviews reviews;

  @InjectMocks private BlueprintAliasAuthorUnlink participant;

  private final UUID userId = UUID.randomUUID();

  @Test
  void runsInTheUnlinkPhaseAtItsPosition() {
    assertThat(participant.phase()).isEqualTo(Phase.UNLINK);
    assertThat(participant.position()).isEqualTo(30);
  }

  @Test
  void refreshesTheReviewWhenOnlyAnAdministratorsAttributionWasCleared() {
    when(aliasRepository.unlinkSubmitter(userId)).thenReturn(1);

    participant.erase(userId, UUID.randomUUID());

    verify(reviews).changed();
  }

  @Test
  void deletesTheMembersPersonalAliases() {
    when(aliasRepository.deletePersonalAliases(userId.toString())).thenReturn(1);
    assertThat(participant.erase(userId, UUID.randomUUID())).isEmpty();

    verify(aliasRepository).deletePersonalAliases(userId.toString());
    verify(aliasRepository).unlinkSubmitter(userId);
    verify(reviews).changed();
    verifyNoMoreInteractions(aliasRepository, reviews);
  }
}
