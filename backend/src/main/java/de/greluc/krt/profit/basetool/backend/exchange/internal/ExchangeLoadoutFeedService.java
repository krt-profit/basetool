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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPageDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutPage;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's loadouts as a snapshot and a change feed for exchange clients, at most {@value
 * MemberLoadoutReader#MAX_LOADOUTS} a page (REQ-LXCH-003). A note write brings its loadout back
 * only to a client that may read the notes.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoadoutFeedService {

  private final MemberLoadoutReader loadouts;
  private final ExchangeFeedReader feedReader;
  private final ExchangeLoadoutEntries entries;
  private final ExchangeHangarMetrics metrics;

  /**
   * Returns one page of the member's loadouts and counts it as a read of the client.
   *
   * @param reader who reads, and what the client may learn
   * @param cursor the cursor the client echoed, or {@code null} for a new snapshot
   * @param limit the page size, clamped to 1 to {@value MemberLoadoutReader#MAX_LOADOUTS}
   * @return the snapshot or feed page
   * @throws ExchangeProblemException {@code 410 CURSOR_EXPIRED} for a cursor older than the
   *     retained changes or not issued by the server
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeLoadoutPageDto page(
      @NotNull ExchangeLoadoutReader reader, @Nullable String cursor, int limit) {
    ExchangeLoadoutPageDto page =
        feedReader.answer(
            cursor,
            Math.min(limit, MemberLoadoutReader.MAX_LOADOUTS),
            (at, afterId, size) -> snapshot(reader, at, afterId, size),
            (after, size) -> feed(reader, after, size));
    metrics.countRead(reader.caller().clientId(), HangarExchangeReadRoute.LOADOUTS);
    return page;
  }

  private @NotNull ExchangeLoadoutPageDto snapshot(
      @NotNull ExchangeLoadoutReader reader,
      @NotNull ExchangeFeedPosition at,
      @NotNull UUID afterId,
      int size) {
    MemberLoadoutPage page = loadouts.page(reader.caller().member(), afterId, size, reader.notes());
    List<MemberLoadout> held = page.loadouts();
    return new ExchangeLoadoutPageDto(
        entries.of(reader, held),
        List.of(),
        ExchangeFeedReader.afterSnapshotPage(at, page.more() ? held.getLast().id() : null),
        page.more());
  }

  private @NotNull ExchangeLoadoutPageDto feed(
      @NotNull ExchangeLoadoutReader reader, @NotNull ExchangeFeedPosition after, int size) {
    UUID member = reader.caller().member();
    ExchangeFeedReader.Changes changes =
        feedReader.changes(member, resources(reader.notes()), after, size);
    ExchangeFeedReader.Split<ExchangeLoadoutDto> split =
        changes.split(
            entries.of(reader, loadouts.byIds(member, changes.ids(), reader.notes())).stream()
                .collect(Collectors.toMap(ExchangeLoadoutDto::loadoutId, Function.identity())));
    return new ExchangeLoadoutPageDto(
        split.items(), split.removed(), changes.nextCursor(), changes.more());
  }

  private static @NotNull Set<ExchangeFeedResource> resources(@NotNull NotesAccess notes) {
    return switch (notes) {
      case GRANTED -> EnumSet.of(ExchangeFeedResource.LOADOUT, ExchangeFeedResource.LOADOUT_NOTE);
      case WITHHELD -> EnumSet.of(ExchangeFeedResource.LOADOUT);
    };
  }
}
