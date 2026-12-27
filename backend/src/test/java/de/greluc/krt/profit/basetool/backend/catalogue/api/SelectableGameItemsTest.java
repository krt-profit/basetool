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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.support.HeldGameItems;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/**
 * The shared lookup that refuses a P4K-retired, an unobtainable or a sourceless game item on a
 * write (REQ-P4K-013, REQ-P4K-048, REQ-P4K-057).
 */
@ExtendWith(MockitoExtension.class)
class SelectableGameItemsTest {

  @Mock private GameItemRepository gameItemRepository;

  private SelectableGameItems lookup;

  @BeforeEach
  void setUp() {
    HeldGameItems.in(gameItemRepository);
    lookup = new SelectableGameItems(gameItemRepository);
  }

  @Test
  void aListedItemIsReturned() {
    GameItem item = item();
    when(gameItemRepository.findById(item.getId())).thenReturn(Optional.of(item));

    assertThat(lookup.require(item.getId())).isSameAs(item);
  }

  @Test
  void anUnknownIdIsNotFound() {
    UUID id = UUID.randomUUID();
    when(gameItemRepository.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> lookup.require(id)).isInstanceOf(NotFoundException.class);
  }

  @Test
  void anItemAMergeRetiresDuringTheWaitGivesTheSurvivor() {
    UUID retired = UUID.randomUUID();
    GameItem survivor = item();
    mergedDuringTheWait(retired, survivor);

    assertThat(lookup.require(retired)).isSameAs(survivor);
  }

  @Test
  void aSurvivorThatIsNotSelectableIsRefusedLikeAChosenItem() {
    UUID retired = UUID.randomUUID();
    GameItem survivor = item();
    survivor.setUnobtainableSince(Instant.now());
    mergedDuringTheWait(retired, survivor);

    assertThatThrownBy(() -> lookup.require(retired))
        .isInstanceOfSatisfying(
            RetiredGameItemException.class,
            e -> assertThat(e.getGameItemId()).isEqualTo(survivor.getId()));
  }

  @Test
  void severalItemsAreHeldTogetherUnderTheirCurrentIds() {
    List<UUID> asked = List.of(UUID.randomUUID(), UUID.randomUUID());
    List<UUID> current = List.of(asked.getFirst(), UUID.randomUUID());
    when(gameItemRepository.resolveLocalIds(asked)).thenReturn(current);

    lookup.holdAll(asked);

    verify(gameItemRepository).holdAgainstMerge(current);
  }

  @Test
  void anItemOnlyLookedUpIsNotHeld() {
    GameItem item = item();
    when(gameItemRepository.findById(item.getId())).thenReturn(Optional.of(item));

    assertThat(lookup.lookUp(item.getId())).isSameAs(item);
    verify(gameItemRepository, never()).holdAgainstMerge(any());
  }

  private void mergedDuringTheWait(UUID retired, GameItem survivor) {
    when(gameItemRepository.resolveLocalIds(List.of(retired)))
        .thenReturn(List.of(retired))
        .thenReturn(List.of(survivor.getId()));
    when(gameItemRepository.holdAgainstMerge(List.of(retired))).thenReturn(List.of());
    when(gameItemRepository.findById(survivor.getId())).thenReturn(Optional.of(survivor));
  }

  @Test
  void anItemTheSweepStampedIsRefusedWithTheCatalogueCode() {
    GameItem item = item();
    item.setP4kDeletedAt(Instant.now());
    when(gameItemRepository.findById(item.getId())).thenReturn(Optional.of(item));

    assertThatThrownBy(() -> lookup.require(item.getId()))
        .isInstanceOfSatisfying(
            RetiredGameItemException.class,
            e -> {
              assertThat(e.code()).isEqualTo("CATALOGUE_ITEM_RETIRED");
              assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
              assertThat(e.extraProperties()).containsEntry("gameItemId", item.getId().toString());
            });
  }

  @Test
  void anItemAnAdminHidIsRefusedWhenAnEntryKeepsIt() {
    GameItem item = item();
    item.setP4kHiddenAt(Instant.now());

    assertThatThrownBy(() -> lookup.requireSelectable(item))
        .isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void anItemAnAdminHidAsUnobtainableIsRefusedLikeARetiredOne() {
    GameItem item = item();
    item.setUnobtainableSince(Instant.now());
    when(gameItemRepository.findById(item.getId())).thenReturn(Optional.of(item));

    assertThatThrownBy(() -> lookup.require(item.getId()))
        .isInstanceOfSatisfying(
            RetiredGameItemException.class,
            e -> {
              assertThat(e.code()).isEqualTo("CATALOGUE_ITEM_RETIRED");
              assertThat(e.extraProperties()).containsEntry("gameItemId", item.getId().toString());
            });
    assertThat(item.isP4kRetired()).as("the hide is no P4K retirement").isFalse();
  }

  @Test
  void anItemOfferedAgainIsSelectable() {
    GameItem item = item();
    item.setUnobtainableSince(Instant.now());
    item.setUnobtainableSince(null);

    assertThat(lookup.requireSelectable(item)).isSameAs(item);
  }

  @Test
  void anItemEverySourceDroppedIsRefused() {
    GameItem item = item();
    item.setScwikiDeletedAt(Instant.now());
    item.setUexItemId(4711);
    item.setUexDeletedAt(Instant.now());

    assertThat(item.isWithoutSource()).isTrue();
    assertThatThrownBy(() -> lookup.requireSelectable(item))
        .isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void aUexOnlyItemWhoseListingUexDeletedIsRefused() {
    GameItem item = item();
    item.setUexItemId(4495);
    item.setUexDeletedAt(Instant.now());

    assertThat(item.isWithoutSource()).isTrue();
    assertThatThrownBy(() -> lookup.requireSelectable(item))
        .isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void anItemTheWikiListsStaysSelectableAfterUexDroppedIt() {
    GameItem item = item();
    item.setScwikiSyncedAt(Instant.now());
    item.setUexItemId(4496);
    item.setUexDeletedAt(Instant.now());

    assertThat(item.isWithoutSource()).isFalse();
    assertThat(lookup.requireSelectable(item)).isSameAs(item);
  }

  @Test
  void anItemNoSourceStampedAsDeletedStaysSelectable() {
    GameItem item = item();

    assertThat(item.isWithoutSource()).isFalse();
    assertThat(lookup.requireSelectable(item)).isSameAs(item);
  }

  @Test
  void anItemTheWikiDroppedStaysSelectableWhileTheP4kOrUexListsIt() {
    GameItem p4k = item();
    p4k.setScwikiDeletedAt(Instant.now());
    p4k.setP4kUuid(UUID.randomUUID());
    GameItem uex = item();
    uex.setScwikiDeletedAt(Instant.now());
    uex.setUexItemId(4712);

    assertThat(lookup.requireSelectable(p4k)).isSameAs(p4k);
    assertThat(lookup.requireSelectable(uex)).isSameAs(uex);
  }

  private static GameItem item() {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setName("Arclight");
    return item;
  }
}
