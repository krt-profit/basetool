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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** When a stored loadout of the member counts in a saved route (REQ-LXCH-010). */
class CountingLoadoutsTest {

  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID MARKED = UUID.randomUUID();
  private static final UUID PLAIN = UUID.randomUUID();
  private static final UUID LOADOUT = UUID.randomUUID();
  private static final RouteShipLoadout FACTORY =
      new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null);
  private static final RouteShipLoadout ACTIVE =
      new RouteShipLoadout(RouteLoadoutKind.ACTIVE, null);

  private final StoredLoadouts stored = mock(StoredLoadouts.class);
  private final CountingLoadouts loadouts = new CountingLoadouts(stored);

  @Test
  void aLoadoutCountsByTheChoiceTodayOrByTheSnapshot() {
    RouteContent byActiveMark = route(hangar(MARKED, null), null);
    RouteContent byNamedActive = route(hangar(MARKED, ACTIVE), null);
    RouteContent byStored =
        route(hangar(PLAIN, new RouteShipLoadout(RouteLoadoutKind.STORED, LOADOUT)), null);
    RouteContent bySnapshot = route(hangar(PLAIN, FACTORY), LOADOUT);
    RouteContent factory = route(hangar(MARKED, FACTORY), null);
    RouteContent unmarked = route(hangar(PLAIN, null), null);
    RouteContent type = route(new RouteShipEntry(MARKED, 1, null, null, 0, null, null, null), null);
    List<RouteContent> all =
        List.of(byActiveMark, byNamedActive, byStored, bySnapshot, factory, unmarked, type);
    when(stored.withActiveLoadout(Set.of(MARKED, PLAIN), MEMBER)).thenReturn(Set.of(MARKED));

    Predicate<RouteContent> counting = loadouts.in(all, MEMBER);

    assertThat(all.stream().map(counting::test).toList())
        .containsExactly(true, true, true, true, false, false, false);
    verify(stored, times(1)).withActiveLoadout(any(), any());
  }

  @NotNull
  private static RouteShipEntry hangar(@NotNull UUID ship, @Nullable RouteShipLoadout loadout) {
    return new RouteShipEntry(null, null, ship, null, 0, null, loadout, null);
  }

  @NotNull
  private static RouteContent route(@NotNull RouteShipEntry entry, @Nullable UUID snapshot) {
    return new RouteContent(
        RouteWorld.request(3, true).withShips(List.of(entry)),
        List.of(
            new RouteJobShip(
                UUID.randomUUID(),
                entry.hangarShipId(),
                64,
                new RouteShipValues(64, List.of(), false, null),
                entry.hangarShipId() == null
                    ? null
                    : new RouteJobLoadout(snapshot, false, List.of()))),
        new RandomRoutes().route(),
        "v1");
  }
}
