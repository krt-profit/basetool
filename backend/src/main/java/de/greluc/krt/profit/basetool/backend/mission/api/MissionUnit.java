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

package de.greluc.krt.profit.basetool.backend.mission.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/** Mission Unit JPA entity. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"mission", "crew", "shipType", "ship", "responsibleUser"})
public class MissionUnit extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "mission_id", nullable = false)
  @JsonIgnore
  private Mission mission;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ship_type_id", nullable = true)
  @Nullable
  private ShipType shipType;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ship_id", nullable = true)
  @OnDelete(action = OnDeleteAction.SET_NULL)
  @Nullable
  private Ship ship;

  @Column @Nullable private Double frequency;

  @Column(nullable = false)
  private boolean highValueUnit = false;

  @Column(nullable = false)
  private String name;

  /**
   * Explicit responsible person for this unit (the mock's "Verantwortlich" select). Nullable — when
   * unset the UI falls back to the assigned ship's owner. {@code ON DELETE SET NULL} mirrors the
   * {@code ship} reference so deleting a user never cascades into mission planning data.
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "responsible_user_id", nullable = true)
  @OnDelete(action = OnDeleteAction.SET_NULL)
  @Nullable
  private User responsibleUser;

  /** Free-text planning note for the unit (e.g. "Eskorte, Gruppe 1"). Nullable. */
  @Column(columnDefinition = "TEXT")
  @Nullable
  private String note;

  /**
   * Crew rows of the unit. Read through {@link #getCrew()}; changed through {@link
   * #addCrew(MissionCrew)}, {@link #removeCrew(UUID)} and {@link #removeCrewOf(UUID)}.
   */
  @OneToMany(mappedBy = "missionUnit", cascade = CascadeType.ALL, orphanRemoval = true)
  @Getter(AccessLevel.NONE)
  private Set<MissionCrew> crew = new HashSet<>();

  /**
   * Returns the crew; mutations go through {@link #addCrew(MissionCrew)}, {@link #removeCrew(UUID)}
   * and {@link #removeCrewOf(UUID)}.
   *
   * @return an unmodifiable view of the unit's crew
   */
  @NotNull
  @UnmodifiableView
  public Set<MissionCrew> getCrew() {
    return Collections.unmodifiableSet(crew);
  }

  /**
   * Adds a crew row and points it at this unit, so the bidirectional association stays consistent
   * before the cascade persists it.
   *
   * @param member the crew row to attach to this unit
   */
  public void addCrew(@NotNull MissionCrew member) {
    member.setMissionUnit(this);
    crew.add(member);
  }

  /**
   * Removes the crew row with the given id (orphan-removal then deletes it on flush).
   *
   * @param crewId the id of the crew row to remove
   * @return {@code true} if a crew row was removed, {@code false} if none had that id
   */
  public boolean removeCrew(@NotNull UUID crewId) {
    return crew.removeIf(member -> crewId.equals(member.getId()));
  }

  /**
   * Removes every crew row of a participant; a row without a participant stays.
   *
   * @param participantId the id of the participant whose crew rows to remove
   */
  public void removeCrewOf(@NotNull UUID participantId) {
    crew.removeIf(member -> {
      MissionParticipant participant = member.getParticipant();
      return participant != null && participantId.equals(participant.getId());
    });
  }
}
