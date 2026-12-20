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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin side of the faction reputations' UEX faction links (REQ-P4K-110): lists the faction
 * reputations with their links, finds UEX factions to link to, and sets, clears or releases a link
 * by hand. Every link change records one {@code CATALOGUE} audit event and pokes the admin room's
 * {@code factions} section.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FactionLinkAdminService {

  /** The most UEX factions a search returns. */
  static final int UEX_FACTION_OPTIONS = 20;

  private final FactionReputationRepository reputationRepository;
  private final FactionRepository uexFactionRepository;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final EntityManager entityManager;

  /**
   * Pages the faction reputations with their links.
   *
   * @param query a fragment of the English name or the class name, or {@code null}
   * @param unlinkedOnly whether only faction reputations without a UEX faction are listed
   * @param pageable the page and its sort
   * @return the page of faction reputations
   */
  @NotNull
  public Page<FactionLinkAdminDto> factions(
      @Nullable String query, boolean unlinkedOnly, @NotNull Pageable pageable) {
    Page<FactionReputation> page =
        reputationRepository.search(
            query == null ? null : LikePatterns.contains(query.toLowerCase(Locale.ROOT)),
            unlinkedOnly,
            pageable);
    Map<UUID, String> names = uexFactionNames(page.getContent());
    return page.map(f -> toDto(f, names));
  }

  /**
   * Finds the UEX factions whose name contains a fragment, in name order.
   *
   * @param query the fragment
   * @return at most {@value #UEX_FACTION_OPTIONS} UEX factions
   */
  @NotNull
  public List<UexFactionOptionDto> uexFactions(@NotNull String query) {
    String fragment = query.strip().toLowerCase(Locale.ROOT);
    return uexFactionRepository.findAll().stream()
        .filter(f -> f.getName() != null && f.getName().toLowerCase(Locale.ROOT).contains(fragment))
        .sorted(UexFactionMatches.BY_NAME)
        .limit(UEX_FACTION_OPTIONS)
        .map(f -> new UexFactionOptionDto(f.getId(), f.getName()))
        .toList();
  }

  /**
   * Sets, clears or releases a faction reputation's UEX faction link by hand, when it still holds
   * the link the admin saw.
   *
   * @param id the faction reputation
   * @param action what the admin does
   * @param uexFactionId the UEX faction for {@link StarmapLinkAction#SET}, else ignored
   * @param expectedUexFactionId the link the admin saw
   * @param expectedManual the manual flag the admin saw
   * @return the faction reputation after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the faction
   *     reputation or the UEX faction does not exist
   * @throws BadRequestException when {@code SET} names no UEX faction
   * @throws ObjectOptimisticLockingFailureException when the link changed meanwhile
   */
  @Transactional
  @NotNull
  public FactionLinkAdminDto changeLink(
      @NotNull UUID id,
      @NotNull StarmapLinkAction action,
      @Nullable UUID uexFactionId,
      @Nullable UUID expectedUexFactionId,
      boolean expectedManual) {
    FactionReputation reputation =
        Entities.require(reputationRepository.findById(id), "Faction reputation not found");
    UUID previous = reputation.getUexFactionId();
    UUID target =
        switch (action) {
          case SET -> {
            if (uexFactionId == null) {
              throw new BadRequestException("A link names the UEX faction.");
            }
            yield Entities.require(
                    uexFactionRepository.findById(uexFactionId), "UEX faction not found")
                .getId();
          }
          case CLEAR -> null;
          case RELEASE -> previous;
        };
    if (reputationRepository.manualLinkUexFaction(
            id, target, action != StarmapLinkAction.RELEASE, expectedUexFactionId, expectedManual)
        != 1) {
      throw new ObjectOptimisticLockingFailureException(FactionReputation.class, id);
    }
    auditRecorder.record(
        switch (action) {
          case SET -> CatalogueAuditEventType.CATALOGUE_FACTION_LINK_SET;
          case CLEAR -> CatalogueAuditEventType.CATALOGUE_FACTION_LINK_CLEARED;
          case RELEASE -> CatalogueAuditEventType.CATALOGUE_FACTION_LINK_RELEASED;
        },
        id,
        reputation.getClassName(),
        null,
        AuditDetails.of("uexFactionId", target).with("previousUexFactionId", previous));
    adminLiveSync.factionsChanged();
    entityManager.refresh(reputation);
    return toDto(reputation, uexFactionNames(List.of(reputation)));
  }

  /**
   * Reads the names of the UEX factions a page of faction reputations links to.
   *
   * @param reputations the faction reputations
   * @return the UEX faction names by id
   */
  @NotNull
  private Map<UUID, String> uexFactionNames(@NotNull List<FactionReputation> reputations) {
    List<UUID> ids =
        reputations.stream()
            .map(FactionReputation::getUexFactionId)
            .filter(Objects::nonNull)
            .toList();
    return ids.isEmpty()
        ? Map.of()
        : uexFactionRepository.findAllById(ids).stream()
            .filter(f -> f.getName() != null)
            .collect(Collectors.toMap(Faction::getId, Faction::getName));
  }

  /**
   * Maps a faction reputation.
   *
   * @param f the faction reputation
   * @param uexFactionNames the UEX faction names by id
   * @return its DTO
   */
  @NotNull
  private static FactionLinkAdminDto toDto(
      @NotNull FactionReputation f, @NotNull Map<UUID, String> uexFactionNames) {
    UUID linked = f.getUexFactionId();
    return new FactionLinkAdminDto(
        f.getId(),
        f.getClassName(),
        f.getName(),
        f.getNameDe(),
        f.getLawful(),
        linked,
        linked == null ? null : uexFactionNames.get(linked),
        f.isUexFactionLinkManual(),
        f.isP4kRetired());
  }
}
