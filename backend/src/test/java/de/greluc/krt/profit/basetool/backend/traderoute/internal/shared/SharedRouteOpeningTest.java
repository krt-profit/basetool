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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.OtherShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which share codes open a route (REQ-TRADE-091). */
class SharedRouteOpeningTest {

  @Test
  void aLoadoutsCodeOpensNoRoute() {
    JobOwner recipient = new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
    ShareLookup lookup = mock(ShareLookup.class);
    SharedRouteService routes = mock(SharedRouteService.class);
    RouteReopening reopening = mock(RouteReopening.class);
    OtherShips otherShips = mock(OtherShips.class);
    when(lookup.open("R7KQ2M9XPD", recipient.memberId()))
        .thenReturn(
            new OpenedShare(
                new ShareCode("R7KQ2M9XPD"),
                new ShareTarget(ShareKind.LOADOUT, UUID.randomUUID())));

    assertThatThrownBy(() ->
            new SharedRouteOpening(lookup, routes, reopening, otherShips)
                .open(recipient, "R7KQ2M9XPD"))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Share not found");
    verifyNoInteractions(routes, reopening, otherShips);
  }
}
