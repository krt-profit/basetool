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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource.LinkKind;
import de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchHitDto;
import de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchService;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** The person search names the owner of a saved route's note, never its text (REQ-TRADE-081). */
@SpringBootTest
@Transactional
class SavedRouteMentionTest {

  private static final String TERM = "ZzzRoutePersonZzz";

  @Autowired private SavedRouteService service;
  @Autowired private RouteJobs jobs;
  @Autowired private PersonSearchService search;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  @Test
  void aHitInANoteNamesTheMemberAndCarriesNoExcerpt() {
    User member = HangarFixtures.of(context).withTag("Mention" + UUID.randomUUID()).user("member");
    JobOwner owner = new JobOwner(member.getId(), RouteJobChannel.WEB);
    service.save(
        owner,
        new SavedRouteCreateRequest(
            JobsForSaving.ended(jobs, owner, new RandomRoutes().route()),
            "Ore run",
            "Bought from " + TERM,
            null));
    entityManager.flush();

    PersonSearchService.PersonSearchResult result = search.search(TERM);

    assertThat(result.hits())
        .containsExactly(
            new PersonSearchHitDto(
                "TRADE_ROUTE",
                "trade_route_saved",
                "note",
                member.getId().toString(),
                null,
                LinkKind.MEMBER.name(),
                member.getEffectiveName()));
    assertThat(result.toString()).doesNotContain(TERM).doesNotContain("Bought");
  }
}
