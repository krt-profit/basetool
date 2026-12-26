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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's perk lists (REQ-P4K-090): each list is matched by its P4K GUID or added,
 * and its perks mirror the catalogue's; a list the catalogue cannot read or does not tell about
 * keeps the stored perks without an attestation. A perk's scope, standing or reward item the
 * catalogue does not list is left out, and its texts are written as the catalogue states them.
 */
@Component
@RequiredArgsConstructor
public class P4kPerkListReconciler {

  /** The columns a list is saved with. */
  private static final P4kMirroredFacts<P4kReputationPerkListDto, ReputationPerkList> IDENTITY =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(ReputationPerkList::getClassName, ReputationPerkList::setClassName)));

  private final ReputationPerkListRepository perkListRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles every perk list; call it after the standings, the scopes and the items.
   *
   * @param records the catalogue's perk lists
   * @param standings the standings of the run
   * @param scopes the scopes of the run
   * @param context the run
   * @return the perk lists of the run, which the faction reputations link to
   */
  @NotNull
  P4kGuidRows<ReputationPerkList> reconcile(
      @NotNull List<P4kReputationPerkListDto> records,
      @NotNull P4kGuidRows<ReputationStanding> standings,
      @NotNull P4kGuidRows<ReputationScope> scopes,
      @NotNull P4kImportContext context) {
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Targets targets = new Targets(standings, scopes, items);
    P4kGuidRows<ReputationPerkList> lists =
        new P4kGuidRows<>(P4kKind.REPUTATION_PERK_LIST, perkListRepository);
    P4kMirroredFacts<P4kReputationPerkListDto, ReputationPerkList> perks =
        new P4kMirroredFacts<>(
            List.of(
                Fact.entries(
                    "perks",
                    row -> row.getPerks().stream().map(targets::stored).toList(),
                    (row, listed) -> row.setPerks(listed.stream().map(targets::toRow).toList()),
                    record ->
                        record
                            .perks()
                            .map(listed -> listed.stream().map(targets::incoming).toList())
                            .map(targets::storable),
                    perk -> perk.withOrigin(null))));
    lists.reconcile(
        records,
        ReputationPerkList::new,
        IDENTITY::mirror,
        pending -> {
          pending.attest(IDENTITY);
          pending.mirror(perks);
        },
        context);
    return lists;
  }

  /**
   * The rows of the run a perk names.
   *
   * @param standings the standings
   * @param scopes the scopes
   * @param items the items by GUID
   */
  private record Targets(
      @NotNull P4kGuidRows<ReputationStanding> standings,
      @NotNull P4kGuidRows<ReputationScope> scopes,
      @NotNull P4kRowIds items) {

    /**
     * Reads a stored perk by the GUIDs of its scope and standing.
     *
     * @param perk the stored perk
     * @return the perk in its compared form
     */
    @NotNull
    PerkByGuid stored(@NotNull ReputationPerk perk) {
      return new PerkByGuid(
          scopes.guidOf(perk.scopeId()),
          standings.guidOf(perk.standingId()),
          perk.perkType(),
          perk.perkName(),
          perk.name(),
          perk.nameDe(),
          perk.description(),
          perk.descriptionDe(),
          perk.rewardItemId(),
          perk.p4kValueOrigin());
    }

    /**
     * Reads a catalogue perk by the GUIDs of the known rows it names.
     *
     * @param perk the catalogue's perk
     * @return the perk in its compared form
     */
    @NotNull
    PerkByGuid incoming(@NotNull P4kReputationPerk perk) {
      return new PerkByGuid(
          scopes.known(perk.scopeGuid()),
          standings.known(perk.standingGuid()),
          perk.perkType(),
          perk.perkName(),
          P4kLocalisedText.enOf(perk.name()),
          P4kFields.germanName(perk.name()),
          P4kLocalisedText.enOf(perk.description()),
          P4kFields.germanName(perk.description()),
          items.id(perk.rewardItemGuid()),
          perk.origin());
    }

    /**
     * Keeps perks their table holds.
     *
     * @param perks the perks in their compared form
     * @return the perks, or {@code null} when one of them does not fit its columns
     */
    @Nullable
    List<PerkByGuid> storable(@NotNull List<PerkByGuid> perks) {
      return perks.stream().map(this::toRow).allMatch(P4kColumnLimits::isStorable) ? perks : null;
    }

    /**
     * Turns a perk in its compared form into the stored form.
     *
     * @param perk the perk
     * @return the stored perk
     */
    @NotNull
    ReputationPerk toRow(@NotNull PerkByGuid perk) {
      return new ReputationPerk(
          scopes.idOf(perk.scope()),
          standings.idOf(perk.standing()),
          perk.perkType(),
          perk.perkName(),
          perk.name(),
          perk.nameDe(),
          perk.description(),
          perk.descriptionDe(),
          perk.rewardItemId(),
          perk.origin());
    }
  }

  /**
   * A perk by the GUIDs of the scope and the standing it names, the form a stored and an incoming
   * perk are compared in.
   *
   * @param scope the scope GUID, or {@code null}
   * @param standing the standing GUID, or {@code null}
   * @param perkType the perk type, or {@code null}
   * @param perkName the perk's own name, or {@code null}
   * @param name the English display name, or {@code null}
   * @param nameDe the German display name, or {@code null}
   * @param description the English description, or {@code null}
   * @param descriptionDe the German description, or {@code null}
   * @param rewardItemId the {@code game_item} id of the reward, or {@code null}
   * @param origin the strictest origin of the perk's values other than its game texts, or {@code
   *     null} for a stored perk without one
   */
  private record PerkByGuid(
      @Nullable UUID scope,
      @Nullable UUID standing,
      @Nullable String perkType,
      @Nullable String perkName,
      @Nullable String name,
      @Nullable String nameDe,
      @Nullable String description,
      @Nullable String descriptionDe,
      @Nullable UUID rewardItemId,
      @With @Nullable P4kValueOrigin origin) {}
}
