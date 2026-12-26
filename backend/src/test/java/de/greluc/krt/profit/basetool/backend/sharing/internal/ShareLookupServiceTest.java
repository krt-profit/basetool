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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers the lookup of share codes and the budget it spends (REQ-TRADE-090). */
@SpringBootTest
@Transactional
class ShareLookupServiceTest {

  @Autowired private ShareCodes shareCodes;
  @Autowired private SharingBans bans;
  @Autowired private ShareRepository shares;
  @Autowired private SharingProperties properties;
  @Autowired private ApplicationContext context;

  private final Set<UUID> closed = new HashSet<>();
  private final UUID reader = UUID.randomUUID();
  private SimpleMeterRegistry registry;
  private ShareLookupService lookup;
  private UUID owner;

  @BeforeEach
  void setUp() {
    owner = HangarFixtures.of(context).withTag("ShareLookup").user("owner").getId();
    registry = new SimpleMeterRegistry();
    lookup = lookupWith(new StubOwner(ShareKind.LOADOUT), new StubOwner(ShareKind.ROUTE));
  }

  @Test
  void aCodeOpensItsTarget_howeverItIsTyped() {
    ShareTarget route = target(ShareKind.ROUTE);
    ShareCode code = shareCodes.share(route, owner);
    OpenedShare expected = new OpenedShare(code, route);

    assertThat(lookup.open(code.value(), reader)).isEqualTo(expected);
    String inGroups = code.value().replaceAll("(.{4})(?=.)", "$1-");
    assertThat(lookup.open(inGroups.toLowerCase(Locale.ROOT), reader)).isEqualTo(expected);
    assertThat(lookup.open(code.value().replace('1', 'l').replace('0', 'o'), reader))
        .isEqualTo(expected);
  }

  @Test
  void everyCodeThatOpensNothing_givesTheSameAnswer() {
    ShareTarget endedTarget = target(ShareKind.LOADOUT);
    ShareCode ended = shareCodes.share(endedTarget, owner);
    shareCodes.end(endedTarget);
    ShareTarget closedTarget = target(ShareKind.LOADOUT);
    ShareCode unavailable = shareCodes.share(closedTarget, owner);
    closed.add(closedTarget.id());
    String unknown = new ShareCodeGenerator().draw().value();

    List<Throwable> answers =
        java.util.stream.Stream.of(ended.value(), unavailable.value(), unknown, "no code", null)
            .map(input -> catchThrowable(() -> lookup.open(input, reader)))
            .toList();

    assertThat(answers)
        .allSatisfy(answer ->
            assertThat(answer)
                .isExactlyInstanceOf(NotFoundException.class)
                .hasMessage(ShareLookupService.NOT_FOUND));
    assertThat(counted(ShareLookupOutcome.UNKNOWN)).isEqualTo(answers.size());
  }

  @Test
  void theCodesOfABannedMember_answerLikeUnknownOnes_alsoAfterTheBan() {
    List<ShareCode> codes =
        List.of(
            shareCodes.share(target(ShareKind.LOADOUT), owner),
            shareCodes.share(target(ShareKind.ROUTE), owner));
    codes.forEach(code -> assertThat(lookup.open(code.value(), reader)).isNotNull());

    bans.ban(owner);

    assertThat(codes).allSatisfy(this::assertUnknown);
    bans.lift(owner);
    assertThat(codes).allSatisfy(this::assertUnknown);
  }

  @Test
  void aKindNoModuleOwns_opensNothing() {
    ShareCode code = shareCodes.share(target(ShareKind.ROUTE), owner);
    ShareLookupService withoutRoutes = lookupWith(new StubOwner(ShareKind.LOADOUT));

    assertThat(catchThrowable(() -> withoutRoutes.open(code.value(), reader)))
        .isExactlyInstanceOf(NotFoundException.class);
  }

  @Test
  void theThirtyFirstLookupWithinAMinute_isRefused_whateverTheOthersOpened() {
    String loadout = shareCodes.share(target(ShareKind.LOADOUT), owner).value();
    String route = shareCodes.share(target(ShareKind.ROUTE), owner).value();
    for (int round = 0; round < 10; round++) {
      lookup.open(loadout, reader);
      lookup.open(route, reader);
      catchThrowable(() -> lookup.open("unknown", reader));
    }

    RateLimitExceededException refusal =
        catchThrowableOfType(RateLimitExceededException.class, () -> lookup.open(loadout, reader));

    assertThat(refusal).isNotNull();
    assertThat(refusal.getRetryAfterSeconds()).isBetween(1L, 60L);
    assertThat(lookup.open(loadout, UUID.randomUUID())).isNotNull();
    assertThat(counted(ShareLookupOutcome.LOADOUT)).isEqualTo(11);
    assertThat(counted(ShareLookupOutcome.ROUTE)).isEqualTo(10);
    assertThat(counted(ShareLookupOutcome.UNKNOWN)).isEqualTo(10);
    assertThat(counted(ShareLookupOutcome.LIMITED)).isEqualTo(1);
  }

  @Test
  void everyOutcome_isCountedFromZero() {
    assertThat(registry.find(SharingMetricNames.LOOKUPS).counters())
        .extracting(counter -> counter.getId().getTag(SharingMetricNames.TAG_OUTCOME))
        .containsExactlyInAnyOrder("loadout", "route", "unknown", "limited");
  }

  private void assertUnknown(ShareCode code) {
    assertThat(catchThrowable(() -> lookup.open(code.value(), reader)))
        .isExactlyInstanceOf(NotFoundException.class)
        .hasMessage(ShareLookupService.NOT_FOUND);
  }

  private ShareLookupService lookupWith(ShareKindOwner... owners) {
    registry = new SimpleMeterRegistry();
    return new ShareLookupService(
        shares, new ShareLookupMetrics(registry), new ShareKindOwners(List.of(owners)), properties);
  }

  private double counted(ShareLookupOutcome outcome) {
    return registry
        .get(SharingMetricNames.LOOKUPS)
        .tag(SharingMetricNames.TAG_OUTCOME, outcome.label())
        .counter()
        .count();
  }

  private static ShareTarget target(ShareKind kind) {
    return new ShareTarget(kind, UUID.randomUUID());
  }

  /** Owns a kind whose targets open unless the test closed them. */
  private final class StubOwner implements ShareKindOwner {

    private final ShareKind kind;

    private StubOwner(ShareKind kind) {
      this.kind = kind;
    }

    @Override
    public ShareKind kind() {
      return kind;
    }

    @Override
    public boolean opensFor(UUID targetId, UUID memberId) {
      return !closed.contains(targetId);
    }

    @Override
    public int endSharesOf(UUID ownerId) {
      throw new UnsupportedOperationException("A lookup ends no share");
    }
  }
}
