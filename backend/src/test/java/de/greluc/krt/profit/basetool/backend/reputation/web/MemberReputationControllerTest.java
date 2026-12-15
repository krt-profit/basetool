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

package de.greluc.krt.profit.basetool.backend.reputation.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationEntryDto;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationResponse;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationService;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSetRequest;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharingDto;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharingRequest;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharings;
import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitOverviewResponse;
import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitOverviewService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The member's endpoints act on the caller from the token, the admin's on the member the path
 * names, the unit endpoint hands over the overview the service scopes, and the sharing endpoints
 * act on the caller's own choice (REQ-REP-002, REQ-REP-003, REQ-REP-007, REQ-REP-008).
 */
@ExtendWith(MockitoExtension.class)
class MemberReputationControllerTest {

  private static final UUID CALLER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b1");
  private static final UUID MEMBER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b2");
  private static final UUID FACTION = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b3");
  private static final UUID SCOPE = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b4");
  private static final MemberReputationSetRequest REQUEST =
      new MemberReputationSetRequest(UUID.fromString("7e5b0000-0000-4000-8000-0000000000b5"), 2L);

  @Mock private MemberReputationService service;
  @Mock private ReputationUnitOverviewService unitService;
  @Mock private MemberReputationSharings sharings;

  private MemberReputationController own;
  private AdminMemberReputationController admin;

  @BeforeEach
  void setUp() {
    own = new MemberReputationController(service);
    admin = new AdminMemberReputationController(service);
  }

  @Test
  void theOwnEndpoints_readSetAndClearTheCallersStandings() {
    MemberReputationResponse view = new MemberReputationResponse(List.of());
    MemberReputationEntryDto stored =
        new MemberReputationEntryDto(REQUEST.standingId(), 3L, Instant.EPOCH);
    when(service.view(CALLER)).thenReturn(view);
    when(service.set(CALLER, FACTION, SCOPE, REQUEST)).thenReturn(stored);

    assertThat(own.viewOwnReputation(CALLER)).isSameAs(view);
    assertThat(own.setOwnStanding(FACTION, SCOPE, REQUEST, CALLER)).isSameAs(stored);
    own.clearOwnStanding(FACTION, SCOPE, 3L, CALLER);

    verify(service).clear(CALLER, FACTION, SCOPE, 3L);
  }

  @Test
  void theAdminEndpoints_readSetAndClearTheNamedMembersStandings() {
    MemberReputationResponse view = new MemberReputationResponse(List.of());
    MemberReputationEntryDto stored =
        new MemberReputationEntryDto(REQUEST.standingId(), 3L, Instant.EPOCH);
    when(service.view(MEMBER)).thenReturn(view);
    when(service.set(MEMBER, FACTION, SCOPE, REQUEST)).thenReturn(stored);

    assertThat(admin.viewMemberReputation(MEMBER)).isSameAs(view);
    assertThat(admin.setMemberStanding(MEMBER, FACTION, SCOPE, REQUEST)).isSameAs(stored);
    admin.clearMemberStanding(MEMBER, FACTION, SCOPE, 3L);

    verify(service).clear(MEMBER, FACTION, SCOPE, 3L);
  }

  @Test
  void theUnitEndpoint_readsTheOverviewTheServiceScopesToTheCaller() {
    ReputationUnitOverviewResponse overview = new ReputationUnitOverviewResponse(List.of());
    when(unitService.overview()).thenReturn(overview);

    assertThat(new ReputationUnitOverviewController(unitService).viewUnitReputation())
        .isSameAs(overview);
  }

  @Test
  void theSharingEndpoints_readAndSetTheCallersOwnChoice() {
    MemberReputationSharingDto off = new MemberReputationSharingDto(false, 0L);
    MemberReputationSharingRequest request = new MemberReputationSharingRequest(true, 0L);
    MemberReputationSharingDto on = new MemberReputationSharingDto(true, 0L);
    when(sharings.view(CALLER)).thenReturn(off);
    when(sharings.update(CALLER, request)).thenReturn(on);
    MemberReputationSharingController controller = new MemberReputationSharingController(sharings);

    assertThat(controller.viewOwnSharing(CALLER)).isSameAs(off);
    assertThat(controller.setOwnSharing(request, CALLER)).isSameAs(on);
  }
}
