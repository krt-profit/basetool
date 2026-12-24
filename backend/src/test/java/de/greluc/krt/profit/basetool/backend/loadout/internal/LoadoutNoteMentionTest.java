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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource.LinkKind;
import de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchHitDto;
import de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchService;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** The person search names a note's owner and leaves the text out (REQ-LOADOUT-051). */
@SpringBootTest
@Transactional
class LoadoutNoteMentionTest {

  private static final String TERM = "ZzzNotedPersonZzz";

  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutService loadouts;
  @Autowired private PersonSearchService search;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  @Test
  void aHitInANote_namesTheMember_andCarriesNoExcerpt() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Mention" + UUID.randomUUID());
    User member = hangar.user("member");
    LoadoutDto loadout =
        loadouts.create(
            member.getId(),
            hangar
                .ship(member, LoadoutFixtures.of(context).withPorts(hangar.shipType("Hull", true)))
                .getId(),
            new LoadoutCreateRequest("Escort", null));
    notes.create(
        member.getId(),
        loadout.id(),
        new LoadoutNoteCreateRequest("hardpoint_shield", "Von " + TERM + " gekauft"));
    entityManager.flush();

    PersonSearchService.PersonSearchResult result = search.search(TERM);

    assertThat(result.hits())
        .containsExactly(
            new PersonSearchHitDto(
                "LOADOUT",
                "ship_loadout_note",
                "note",
                member.getId().toString(),
                null,
                LinkKind.MEMBER.name(),
                member.getEffectiveName()));
    assertThat(result.toString()).doesNotContain(TERM).doesNotContain("gekauft");
  }
}
