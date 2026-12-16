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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One run's pass over the item loadouts (REQ-P4K-101), stored per item with each port's display
 * name resolved through the catalogue's texts; a resolved name's origin joins the port's.
 */
final class ItemLoadoutTrees extends LoadoutTrees<GameItemLoadoutPort> {

  /** The most owners one sweep delete names. */
  private static final int SWEEP_BATCH = 1000;

  /** The catalogue's texts by key, for the ports' display names. */
  private final P4kGameTexts texts;

  /** The items' ports. */
  private final GameItemLoadoutPortRepository portRepository;

  /** The items' tree digests. */
  private final GameItemLoadoutDigestRepository digestRepository;

  /**
   * Starts the pass.
   *
   * @param items the items by P4K GUID, both the trees' owners and the ports' default items
   * @param records the catalogue's items, for the report rows
   * @param texts the catalogue's texts by key
   * @param context the run
   * @param entityManager the persistence context the trees are written through
   * @param portRepository the items' ports
   * @param digestRepository the items' tree digests
   */
  ItemLoadoutTrees(
      @NotNull P4kRowIds items,
      @NotNull List<P4kItemDto> records,
      @NotNull P4kGameTexts texts,
      @NotNull P4kImportContext context,
      @NotNull EntityManager entityManager,
      @NotNull GameItemLoadoutPortRepository portRepository,
      @NotNull GameItemLoadoutDigestRepository digestRepository) {
    super(
        P4kKind.ITEM,
        items,
        items,
        records,
        context,
        context.isApply() ? storedDigests(digestRepository) : Map.of(),
        entityManager);
    this.texts = texts;
    this.portRepository = portRepository;
    this.digestRepository = digestRepository;
  }

  /**
   * Reads the stored digest of every item's tree.
   *
   * @param digestRepository the items' tree digests
   * @return the digests by item
   */
  @NotNull
  private static Map<UUID, byte[]> storedDigests(
      @NotNull GameItemLoadoutDigestRepository digestRepository) {
    Map<UUID, byte[]> byItem = new HashMap<>();
    for (GameItemLoadoutDigestRepository.StoredDigest stored : digestRepository.findAllDigests()) {
      byItem.put(stored.getGameItemId(), stored.getDigest());
    }
    return byItem;
  }

  @NotNull
  @Override
  GameItemLoadoutPort newPort(@NotNull UUID ownerId) {
    GameItemLoadoutPort port = new GameItemLoadoutPort();
    port.setOwnerItemId(ownerId);
    return port;
  }

  @Override
  void describe(@NotNull GameItemLoadoutPort port, @NotNull P4kLoadoutPortDto dto) {
    P4kLocalisedText name = texts.byKey(port.getDisplayNameKey());
    if (name == null) {
      return;
    }
    port.setDisplayNameEn(P4kLocalisedText.enOf(name));
    port.setDisplayNameDe(P4kLocalisedText.deOf(name));
    port.setP4kValueOrigin(dto.origin().and(name.origin()));
  }

  @Override
  void counted(int ports) {
    context().getReport().itemLoadoutWritten(ports);
  }

  @Override
  byte @NotNull [] digest(@NotNull List<GameItemLoadoutPort> ports) {
    return LoadoutTreeDigest.ofItemTree(ports);
  }

  @NotNull
  @Override
  Object newDigest(@NotNull UUID ownerId, byte @NotNull [] digest) {
    return new GameItemLoadoutDigest(ownerId, digest);
  }

  @Override
  void deleteTrees(@NotNull List<UUID> ownerIds) {
    portRepository.deleteTrees(ownerIds);
    digestRepository.deleteDigests(ownerIds);
  }

  /**
   * Deletes the trees and digests of the items with a stored tree or digest the run did not store a
   * tree for, in batches, so no statement names every listed item.
   *
   * @param kept the items the run stored a tree for; never empty
   */
  @Override
  void deleteTreesExcept(@NotNull Set<UUID> kept) {
    Set<UUID> outdated = new HashSet<>(portRepository.findOwnerItemIds());
    outdated.addAll(digestedBefore());
    outdated.removeAll(kept);
    List<UUID> owners = List.copyOf(outdated);
    for (int from = 0; from < owners.size(); from += SWEEP_BATCH) {
      deleteTrees(owners.subList(from, Math.min(owners.size(), from + SWEEP_BATCH)));
    }
  }
}
