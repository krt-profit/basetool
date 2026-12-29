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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutShared;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedLoadoutView;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers sharing as another module uses it (REQ-LXCH-008, REQ-LXCH-009, REQ-LOADOUT-045). */
@SpringBootTest
@Transactional
class LoadoutSharingServiceTest {

  @Autowired private LoadoutSharing sharing;
  @Autowired private ShareLookup lookup;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ApplicationContext context;

  private EquipmentFixtures parts;
  private User owner;
  private User recipient;
  private UUID ship;
  private UUID source;
  private UUID target;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Shr" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    owner = hangar.user("owner");
    recipient = hangar.user("recipient");
    ship = hangar.ship(owner, parts.type).getId();
    source = create("Escort");
    target = hangar.ship(recipient, parts.type).getId();
    equipment.save(
        owner.getId(),
        source,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(SHIELD, parts.otherShield, Acquisition.PLEDGE, null, null),
                entry(NOSE, null)),
            null,
            List.of()));
  }

  @Test
  void onlyTheFirstShare_isAStartedOne() {
    LoadoutShared first = sharing.share(owner.getId(), source);
    LoadoutShared again = sharing.share(owner.getId(), source);

    assertThat(first.started()).isTrue();
    assertThat(again).isEqualTo(new LoadoutShared(first.shareId(), first.code(), false));
    assertThat(audits("LOADOUT_SHARED")).hasSize(1);
  }

  @Test
  void aForeignLoadout_isNeitherSharedNorEnded() {
    sharing.share(owner.getId(), source);

    assertThatThrownBy(() -> sharing.share(recipient.getId(), source))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> sharing.end(recipient.getId(), source))
        .isInstanceOf(NotFoundException.class);
    assertThat(sharing.share(owner.getId(), source).started()).isFalse();
  }

  @Test
  void anOpenedShare_showsTheBuild_andTheCounts() {
    SharedLoadoutView view = sharing.view(opened()).orElseThrow();

    assertThat(view.name()).isEqualTo("Escort");
    assertThat(view.shipTypeId()).isEqualTo(parts.type.getId());
    assertThat(view.dormant()).isFalse();
    assertThat(view.entriesWithoutSlot()).isZero();
    assertThat(view.slots())
        .filteredOn(ResolvedSlotView::memberSet)
        .extracting(ResolvedSlotView::path)
        .containsExactlyInAnyOrder(SHIELD, NOSE);
  }

  @Test
  void aTakeOverWithoutAName_takesTheNameOfTheShare() {
    OpenedShare share = opened();

    assertThat(sharing.takeOver(recipient.getId(), share, target, null).name()).isEqualTo("Escort");
    assertThat(sharing.takeOver(recipient.getId(), share, target, "Mine").name()).isEqualTo("Mine");
  }

  @Test
  void aTakeOverUnderANameThatIsNotAllowed_isRefused() {
    OpenedShare share = opened();

    assertThatThrownBy(() -> sharing.takeOver(recipient.getId(), share, target, "\u202e"))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal ->
                assertThat(refusal.getProblemCode())
                    .isEqualTo(LoadoutProblemCode.LOADOUT_NAME_NOT_ALLOWED));
  }

  @Test
  void sharesAnUndoEnds_areRecordedWithTheUndoAsCause_andTheOthersStay() {
    UUID kept = create("Kept");
    sharing.share(owner.getId(), source);
    sharing.share(owner.getId(), kept);
    UUID unshared = create("Unshared");

    int ended = sharing.endForUndo(owner.getId(), List.of(source, unshared));

    assertThat(ended).isEqualTo(1);
    assertThat(audits("LOADOUT_SHARE_ENDED")).containsExactly("endedBy=UNDO");
    assertThat(sharing.share(owner.getId(), kept).started()).isFalse();
  }

  private @NotNull OpenedShare opened() {
    return lookup.open(sharing.share(owner.getId(), source).code().value(), recipient.getId());
  }

  private @NotNull UUID create(@NotNull String name) {
    return loadouts.create(owner.getId(), ship, new LoadoutCreateRequest(name, null)).id();
  }

  private @NotNull List<@Nullable Object> audits(@NotNull String event) {
    context.getBean(EntityManager.class).flush();
    return LoadoutFixtures.of(context).audits(owner.getId()).stream()
        .filter(row -> event.equals(row.get("event_type")))
        .map(row -> row.get("details"))
        .toList();
  }
}
