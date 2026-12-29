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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Tells the open admin starmap, shops, factions, items, P4K import, P4K corrections and loaner
 * matrix pages that what they list changed (REQ-FE-010, REQ-FE-015): after the commit, one frame to
 * the global {@link LiveSyncTopicClass#CATALOGUE_ADMIN} room naming the page's section, never for a
 * rolled-back write. An admin's change of a map object goes to the members' room beside it ({@link
 * CatalogueLiveSync#starmapChanged()}, REQ-MAP-014).
 */
@Component
@RequiredArgsConstructor
public class CatalogueAdminLiveSync {

  /**
   * Section of the admin starmap page: the objects, their visibility, storage places and links, and
   * the storage-place proposals.
   */
  public static final String STARMAP = "starmap";

  /** Section of the admin shops page: the shops and their terminal links. */
  public static final String SHOPS = "shops";

  /**
   * Section of the admin factions page: the faction reputations and their UEX faction links
   * (REQ-P4K-110).
   */
  public static final String FACTIONS = "factions";

  /** Section of the admin items page: the game items and their obtainability (REQ-P4K-048). */
  public static final String ITEMS = "items";

  /** Section of the P4K import page: the applied runs and the import-due banner. */
  public static final String RUNS = "runs";

  /** Section of the P4K import page: the open review cases. */
  public static final String REVIEW = "review";

  /**
   * Section of the P4K corrections page: the scmdb list in force, its live corrections and the
   * disabled addresses (REQ-P4K-099).
   */
  public static final String SCMDB = "scmdb";

  /** Section of the P4K corrections page: the list of corrections (REQ-P4K-108). */
  public static final String CORRECTIONS = "corrections";

  /**
   * Section of the loaner matrix page: the tab „Revisionen" with the last read (REQ-HANGAR-026).
   */
  public static final String LOANER_REVISIONS = "loaner-revisions";

  /** Section of the loaner matrix page: the tab „Texte" with every text (REQ-HANGAR-029). */
  public static final String LOANER_TEXTS = "loaner-texts";

  /**
   * Section of the loaner matrix page: the tab „Paare" with every granting type (REQ-HANGAR-040).
   */
  public static final String LOANER_PAIRS = "loaner-pairs";

  /** The kinds whose applied corrections have markers on member pages. */
  private static final Set<P4kKind> MARKED_KINDS =
      Set.of(P4kKind.ITEM, P4kKind.COMMODITY, P4kKind.SHIP, P4kKind.BLUEPRINT);

  private final LiveSyncPublisher publisher;

  /** The members' catalogue room, which the open starmaps hear. */
  private final CatalogueLiveSync catalogueLiveSync;

  /**
   * Announces that the loaner matrix changed: a read of the RSI loaner article ended, whatever it
   * came to, a text's mapping, a pair override or the revision in force changed. Every tab reads
   * the matrix: „Revisionen" the open texts and the dry run, „Texte" every text, „Paare" the pairs
   * the applied revision names.
   */
  public void loanerMatrixChanged() {
    announce(List.of(LOANER_REVISIONS, LOANER_TEXTS, LOANER_PAIRS));
  }

  /**
   * Announces that an object's visibility or surface type or a storage place changed, to the admin
   * page and to the open starmaps.
   */
  public void starmapChanged() {
    announce(List.of(STARMAP));
    catalogueLiveSync.starmapChanged();
  }

  /**
   * Announces that a place link and its dependent review proposals changed, to the admin pages and
   * to the open starmaps.
   */
  public void starmapLinksChanged() {
    announce(List.of(STARMAP, REVIEW));
    catalogueLiveSync.starmapChanged();
  }

  /** Announces that a storage-place proposal was dismissed, which no map shows. */
  public void storageProposalsChanged() {
    announce(List.of(STARMAP));
  }

  /**
   * Announces that a shop's terminal link, which places the shop on the map, and its review
   * proposals changed, to the admin pages and to the open starmaps.
   */
  public void shopsChanged() {
    announce(List.of(SHOPS, REVIEW));
    catalogueLiveSync.starmapChanged();
  }

  /** Announces that a faction reputation's UEX faction link and review proposals changed. */
  public void factionsChanged() {
    announce(List.of(FACTIONS, REVIEW));
  }

  /**
   * Announces that the admin item list changed: an admin hid a game item as not obtainable or
   * offered it again, a P4K review hid an item, or an APPLY added, changed, retired or brought back
   * an item.
   */
  public void itemsChanged() {
    announce(List.of(ITEMS));
  }

  /** Announces that a review case was resolved. */
  public void reviewChanged() {
    announce(List.of(REVIEW));
  }

  /**
   * Announces that a read stored scmdb's list or a curator disabled or enabled an address; both can
   * make or lift scmdb corrections.
   */
  public void scmdbChanged() {
    announce(List.of(SCMDB, CORRECTIONS));
  }

  /**
   * Announces that a curator created, changed or lifted a correction, or kept or lifted one from
   * its review case.
   */
  public void correctionsChanged() {
    announce(List.of(CORRECTIONS));
  }

  /**
   * Refreshes the member pages after a change to an applied marker or its removal.
   *
   * @param correction the changed or lifted correction
   */
  public void markerChanged(@NotNull P4kCorrection correction) {
    if (correction.getLastAppliedRunId() != null
        && correction.getLastSeenRawValue() != null
        && MARKED_KINDS.contains(correction.getKind())) {
      catalogueLiveSync.announceAfterCommit();
    }
  }

  /**
   * Announces that an APPLY ran: it may have changed the starmap tree, its links, the shop links
   * and the faction links, it adds a run, it opens and closes review cases, it follows scmdb's list
   * and it records the raw value each correction met.
   */
  public void applied() {
    announce(List.of(STARMAP, SHOPS, FACTIONS, RUNS, REVIEW, SCMDB, CORRECTIONS));
  }

  /**
   * Announces sections after the commit.
   *
   * @param sections the page sections
   */
  private void announce(@NotNull List<String> sections) {
    publisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE_ADMIN), sections);
  }
}
