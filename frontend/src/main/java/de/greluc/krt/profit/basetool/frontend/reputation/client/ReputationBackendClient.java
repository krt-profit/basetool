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

package de.greluc.krt.profit.basetool.frontend.reputation.client;

import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationEntryDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSetRequest;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSharingDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSharingRequest;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitOverviewResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the reputation domain: the caller's own standings (REQ-REP-002), an
 * admin's management of a member's standings (REQ-REP-003), the unit overview (REQ-REP-007) and the
 * caller's Kartell-wide sharing (REQ-REP-008), over {@link BackendApiClient}.
 */
@Service
@RequiredArgsConstructor
public class ReputationBackendClient {

  private static final String OWN = "/api/v1/reputation/me";
  private static final String OWN_SCOPE = OWN + "/factions/{factionId}/scopes/{scopeId}";
  private static final String MEMBER = "/api/v1/reputation/admin/users/{userId}";
  private static final String MEMBER_SCOPE = MEMBER + "/factions/{factionId}/scopes/{scopeId}";
  private static final String UNITS = "/api/v1/reputation/units/overview";
  private static final String OWN_SHARING = OWN + "/sharing";

  /** Sends every call through the one filter chain and error mapping. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads the factions the caller may rank, with the caller's standings.
   *
   * @return the factions, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationResponse ownReputation() {
    return backendApiClient.get(OWN, MemberReputationResponse.class);
  }

  /**
   * Reads who in the caller's org units holds which standing; the backend narrows it to the
   * caller's reach.
   *
   * @return every faction with its ladders and holders, or {@code null} when the backend sent no
   *     body
   */
  @Nullable
  public ReputationUnitOverviewResponse unitOverview() {
    return backendApiClient.get(UNITS, ReputationUnitOverviewResponse.class);
  }

  /**
   * Reads whether the caller shows their standings to every org unit, with the setting's version.
   *
   * @return the opt-in, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationSharingDto ownSharing() {
    return backendApiClient.get(OWN_SHARING, MemberReputationSharingDto.class);
  }

  /**
   * Sets whether the caller shows their standings to every org unit.
   *
   * @param request the new value and the version the page last read
   * @return the stored opt-in and its version, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationSharingDto updateOwnSharing(
      @NotNull MemberReputationSharingRequest request) {
    return backendApiClient.put(OWN_SHARING, request, MemberReputationSharingDto.class);
  }

  /**
   * Stores the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the page last saw
   * @return the stored standing, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationEntryDto setOwnStanding(
      @NotNull UUID factionId, @NotNull UUID scopeId, @NotNull MemberReputationSetRequest request) {
    return backendApiClient.put(
        OWN_SCOPE, request, MemberReputationEntryDto.class, factionId, scopeId);
  }

  /**
   * Clears the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the page last saw
   */
  public void clearOwnStanding(@NotNull UUID factionId, @NotNull UUID scopeId, long version) {
    backendApiClient.delete(
        OWN_SCOPE + "?version={version}", Void.class, factionId, scopeId, version);
  }

  /**
   * Reads the factions a member may rank, with the member's standings; admin only.
   *
   * @param userId the member
   * @return the factions, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationResponse memberReputation(@NotNull UUID userId) {
    return backendApiClient.get(MEMBER, MemberReputationResponse.class, userId);
  }

  /**
   * Stores a member's standing in one scope of one faction; admin only.
   *
   * @param userId the member
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the page last saw
   * @return the stored standing, or {@code null} when the backend sent no body
   */
  @Nullable
  public MemberReputationEntryDto setMemberStanding(
      @NotNull UUID userId,
      @NotNull UUID factionId,
      @NotNull UUID scopeId,
      @NotNull MemberReputationSetRequest request) {
    return backendApiClient.put(
        MEMBER_SCOPE, request, MemberReputationEntryDto.class, userId, factionId, scopeId);
  }

  /**
   * Clears a member's standing in one scope of one faction; admin only.
   *
   * @param userId the member
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the page last saw
   */
  public void clearMemberStanding(
      @NotNull UUID userId, @NotNull UUID factionId, @NotNull UUID scopeId, long version) {
    backendApiClient.delete(
        MEMBER_SCOPE + "?version={version}", Void.class, userId, factionId, scopeId, version);
  }

  /**
   * Reads a member's user record, for the name the admin's member tab shows.
   *
   * @param userId the member
   * @return the record, or {@code null} when the backend sent no body
   */
  @Nullable
  public UserDto member(@NotNull UUID userId) {
    return backendApiClient.get("/api/v1/users/{id}", UserDto.class, userId);
  }
}
