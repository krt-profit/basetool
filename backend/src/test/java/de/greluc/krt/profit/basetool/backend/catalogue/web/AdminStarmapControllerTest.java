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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.SeenStarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapAdminService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapLinkAction;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapLinkChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapPlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapStorageProposals;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StoragePlaceChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StoragePlaceRelinker;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UnconfirmedUexPlaces;
import de.greluc.krt.profit.basetool.backend.catalogue.web.AdminStarmapController.StarmapLinkRequest;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a link request does to the storage place it names (REQ-P4K-117). */
class AdminStarmapControllerTest {

  private static final UUID CITY = UUID.randomUUID();
  private static final SeenStarmapObject TARGET =
      new SeenStarmapObject(UUID.randomUUID(), UUID.randomUUID());
  private static final SeenStarmapObject PLACE =
      new SeenStarmapObject(UUID.randomUUID(), UUID.randomUUID());

  private final StarmapAdminService service = mock(StarmapAdminService.class);
  private final AdminStarmapController controller =
      new AdminStarmapController(
          service, mock(StarmapStorageProposals.class), mock(UnconfirmedUexPlaces.class));

  @Test
  void aPlaceThatMoves_isRelinked() {
    link(StarmapLinkAction.SET, PLACE.guid(), StoragePlaceChange.MOVE, null);

    verify(service)
        .relinkStoragePlace(
            new StoragePlaceRelinker.Relink(
                StarmapPlaceKind.CITY, CITY, TARGET, PLACE, PLACE.id(), true));
    verifyNoMoreInteractions(service);
  }

  @Test
  void aPlaceThatStays_isLeftBehindByTheLink() {
    link(StarmapLinkAction.SET, PLACE.guid(), StoragePlaceChange.LEAVE, null);

    verify(service)
        .changeLink(
            new StarmapLinkChange(
                StarmapPlaceKind.CITY,
                CITY,
                StarmapLinkAction.SET,
                TARGET,
                PLACE,
                false,
                PLACE.id(),
                true));
    verifyNoMoreInteractions(service);
  }

  @Test
  void aConfirmedJoin_reachesTheService() {
    link(StarmapLinkAction.SET, PLACE.guid(), StoragePlaceChange.LEAVE, true);

    verify(service)
        .changeLink(
            new StarmapLinkChange(
                StarmapPlaceKind.CITY,
                CITY,
                StarmapLinkAction.SET,
                TARGET,
                PLACE,
                true,
                PLACE.id(),
                true));
  }

  @Test
  void aNamedPlace_needsItsGuidAndWhatItDoes() {
    assertThatThrownBy(() -> link(StarmapLinkAction.SET, null, StoragePlaceChange.LEAVE, null))
        .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() -> link(StarmapLinkAction.SET, PLACE.guid(), null, null))
        .isInstanceOf(BadRequestException.class);
    verifyNoInteractions(service);
  }

  @Test
  void onlyANewLink_leavesAPlaceBehind() {
    assertThatThrownBy(
            () -> link(StarmapLinkAction.CLEAR, PLACE.guid(), StoragePlaceChange.LEAVE, null))
        .isInstanceOf(BadRequestException.class);
    verifyNoInteractions(service);
  }

  /**
   * Sends a link request for a city whose storage place stands on its present object.
   *
   * @param action what the admin does
   * @param placeGuid the GUID the admin saw at the place, or {@code null}
   * @param change what the place does, or {@code null}
   * @param joins whether the admin confirmed that the target's place takes the city
   */
  private void link(
      @NotNull StarmapLinkAction action,
      @Nullable UUID placeGuid,
      @Nullable StoragePlaceChange change,
      @Nullable Boolean joins) {
    controller.changeLink(
        StarmapPlaceKind.CITY,
        CITY,
        new StarmapLinkRequest(
            action,
            TARGET.id(),
            TARGET.guid(),
            PLACE.id(),
            true,
            PLACE.id(),
            placeGuid,
            change,
            joins));
  }
}
