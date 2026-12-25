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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFireModeReconciler.Mode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.Beam;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.Tool;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link P4kFireModeReconciler}: a row reads back exactly as the catalogue stated it, so an
 * unchanged list is never rewritten (REQ-P4K-030, REQ-P4K-085, ADR-0449).
 */
@ExtendWith(MockitoExtension.class)
class P4kFireModeReconcilerTest {

  private static final Mode PLASMA =
      mode(
          new FireMode(
              0,
              WeaponFireModeKind.CONDITIONAL,
              WeaponAmmunitionRole.PRIMARY,
              8,
              5.75,
              385.0,
              null,
              null,
              900.0,
              new WeaponModeDetails(null, new WeaponBurst(3, 0.3), null, null, null, null, null)));

  private static final Mode SLUG =
      mode(
          new FireMode(
              0,
              WeaponFireModeKind.CONDITIONAL,
              WeaponAmmunitionRole.SECONDARY,
              1,
              50.0,
              200.0,
              null,
              null,
              null,
              null));

  private static final Mode ROLELESS = tool(0, WeaponFireModeKind.OTHER, null);

  private static final Mode BEAM =
      mode(
          new FireMode(
              1,
              WeaponFireModeKind.BEAM,
              null,
              null,
              null,
              null,
              new Beam(1750.0, 60.0, 180.0),
              null,
              null,
              null));

  private static final Mode REPAIR =
      tool(2, WeaponFireModeKind.SALVAGE_REPAIR, new Tool(10.0, 12.0, 0.8, null, null));

  private static final Mode HEALING =
      tool(3, WeaponFireModeKind.HEALING, new Tool(null, null, null, 8.0, null));

  private static final Mode GATHERING =
      tool(4, WeaponFireModeKind.GATHERING, new Tool(null, null, null, null, 2.5));

  @Mock private GameItemWeaponModeRepository repository;
  @Mock private EntityManager entityManager;
  @InjectMocks private P4kFireModeReconciler reconciler;

  private static Mode mode(FireMode values) {
    return new Mode(values, P4kValueOrigin.UNENCRYPTED);
  }

  private static Mode tool(int index, WeaponFireModeKind kind, Tool tool) {
    return mode(new FireMode(index, kind, null, null, null, null, null, tool, null, null));
  }

  @Test
  void aStoredRow_readsBackAsItWasStated() {
    UUID itemId = UUID.randomUUID();
    GameItem item = new GameItem();
    item.setId(itemId);
    when(entityManager.getReference(GameItem.class, itemId)).thenReturn(item);
    List<Mode> modes =
        List.of(PLASMA, SLUG, BEAM, REPAIR, HEALING, GATHERING, reconciler.unattested(ROLELESS));

    List<GameItemWeaponMode> rows =
        IntStream.range(0, modes.size())
            .mapToObj(at -> (GameItemWeaponMode) reconciler.entity(itemId, at, modes.get(at)))
            .toList();
    when(repository.findByGameItemIdOrderByPosition(itemId)).thenReturn(rows);

    assertThat(rows)
        .extracting(GameItemWeaponMode::getPosition)
        .containsExactly(0, 1, 2, 3, 4, 5, 6);
    assertThat(rows).extracting(GameItemWeaponMode::getGameItem).containsOnly(item);
    assertThat(reconciler.storedRows(itemId)).isEqualTo(modes);
  }

  @Test
  void rowsOfOneKey_keepTheirOrder() {
    Mode slower = mode(copyWithRate(SLUG.values(), 100.0));

    assertThat(reconciler.ordered(List.of(BEAM, ROLELESS, SLUG, slower, PLASMA)))
        .containsExactly(PLASMA, SLUG, slower, ROLELESS, BEAM);
    assertThat(reconciler.key(slower.values())).isEqualTo(reconciler.key(SLUG.values()));
  }

  private static FireMode copyWithRate(FireMode mode, double rate) {
    return new FireMode(
        mode.modeIndex(),
        mode.kind(),
        mode.ammunitionRole(),
        mode.pellets(),
        mode.damagePerPellet(),
        rate,
        mode.beam(),
        mode.tool(),
        mode.flightDistance(),
        mode.details());
  }
}
