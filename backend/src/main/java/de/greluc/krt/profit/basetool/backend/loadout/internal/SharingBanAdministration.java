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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import de.greluc.krt.profit.basetool.backend.sharing.api.EndedShares;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBan;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sets, lifts and lists the sharing bans for administrators, with the audit, the notice to the
 * member and the live update (REQ-LOADOUT-042). Setting a ban that stands and lifting one that does
 * not change nothing and leave no trace.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SharingBanAdministration {

  static final String MEMBER_NOT_FOUND = "Member not found";

  private final SharingBans bans;
  private final UserRepository users;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;

  /**
   * Lists the banned members, the latest ban first.
   *
   * @param page the page to read
   * @return the bans of the page
   */
  @Transactional(readOnly = true)
  public @NotNull Page<SharingBanDto> list(@NotNull Pageable page) {
    Page<SharingBan> found = bans.list(page);
    Map<UUID, String> names =
        users.findAllById(found.map(SharingBan::memberId).getContent()).stream()
            .collect(Collectors.toMap(User::getId, User::getEffectiveName));
    List<SharingBanDto> named =
        found.stream()
            .flatMap(ban ->
                Optional.ofNullable(names.get(ban.memberId()))
                    .map(name -> new SharingBanDto(ban.memberId(), name, ban.since()))
                    .stream())
            .toList();
    return new PageImpl<>(named, page, found.getTotalElements());
  }

  /**
   * Bans a member from sharing and ends everything the member shares.
   *
   * @param memberId the member
   * @throws NotFoundException when there is no such member
   */
  public void set(@NotNull UUID memberId) {
    lockMember(memberId);
    Optional<EndedShares> ended = bans.ban(memberId);
    if (ended.isEmpty()) {
      return;
    }
    record(
        LoadoutAuditEventType.SHARING_BAN_SET,
        memberId,
        AuditDetails.of("loadoutShares", ended.get().of(ShareKind.LOADOUT))
            .with("routeShares", ended.get().of(ShareKind.ROUTE)));
    eventPublisher.publishEvent(LoadoutNotices.sharingBanSet(memberId));
    announce(memberId);
  }

  /**
   * Lifts a member's ban. No ended share comes back.
   *
   * @param memberId the member
   * @throws NotFoundException when there is no such member
   */
  public void lift(@NotNull UUID memberId) {
    lockMember(memberId);
    if (!bans.lift(memberId)) {
      return;
    }
    record(LoadoutAuditEventType.SHARING_BAN_LIFTED, memberId, null);
    eventPublisher.publishEvent(LoadoutNotices.sharingBanLifted(memberId));
    announce(memberId);
  }

  private void lockMember(@NotNull UUID memberId) {
    bans.lock(memberId);
    if (!users.existsById(memberId)) {
      throw new NotFoundException(MEMBER_NOT_FOUND);
    }
  }

  private void record(
      @NotNull LoadoutAuditEventType type, @NotNull UUID memberId, @Nullable AuditDetails details) {
    auditRecorder.record(type, memberId, null, memberId, details);
  }

  private void announce(@NotNull UUID memberId) {
    liveSync.loadoutsChanged(memberId);
    liveSync.bansChanged();
  }
}
