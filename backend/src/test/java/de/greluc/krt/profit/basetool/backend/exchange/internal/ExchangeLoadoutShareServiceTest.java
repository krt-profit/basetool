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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOpenedShareDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;

/** What a client learns of a share that is no loadout (REQ-LXCH-009). */
@ExtendWith(MockitoExtension.class)
class ExchangeLoadoutShareServiceTest {

  private static final String CODE = "R1KQ2M9X0D";

  @Mock private ShareLookup lookup;
  @Mock private LoadoutSharing sharing;
  @Mock private ExchangeGate gate;
  @Mock private Authentication authentication;
  @InjectMocks private ExchangeLoadoutShareService service;

  @Test
  void aRoutesCode_opensAsItsKindOnly() {
    UUID member = UUID.randomUUID();
    when(lookup.open(CODE, member))
        .thenReturn(
            new OpenedShare(
                ShareCode.parse(CODE).orElseThrow(),
                new ShareTarget(ShareKind.ROUTE, UUID.randomUUID())));

    assertThat(
            service.open(
                new ExchangeCaller(member, "client", "installation"), CODE, authentication))
        .isEqualTo(new ExchangeOpenedShareDto(ShareKind.ROUTE, null));
    verifyNoInteractions(sharing);
  }
}
