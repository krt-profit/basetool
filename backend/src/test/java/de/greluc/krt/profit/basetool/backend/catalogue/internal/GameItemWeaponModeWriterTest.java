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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.Beam;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link GameItemWeaponModeWriter}: the catalogue's entries replace the stored ones position by
 * position, each with the origin of the item's stats (REQ-P4K-030, REQ-P4K-085, ADR-0449).
 */
@ExtendWith(MockitoExtension.class)
class GameItemWeaponModeWriterTest {

  private static final P4kValueOrigin ORIGIN = P4kValueOrigin.UNENCRYPTED;

  private static final FireMode PLASMA =
      new FireMode(
          0,
          WeaponFireModeKind.CONDITIONAL,
          WeaponAmmunitionRole.PRIMARY,
          8,
          5.75,
          385.0,
          null,
          null,
          null,
          null);

  private static final FireMode SLUG =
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
          null);

  private static final FireMode CHARGED =
      new FireMode(1, WeaponFireModeKind.CHARGED, null, null, null, null, null, null, null, null);

  private static final FireMode BEAM =
      new FireMode(
          0,
          WeaponFireModeKind.BEAM,
          null,
          null,
          null,
          null,
          new Beam(1750.0, 60.0, 180.0),
          null,
          null,
          null);

  private static final FireMode REPAIR =
      new FireMode(
          0,
          WeaponFireModeKind.SALVAGE_REPAIR,
          null,
          null,
          null,
          null,
          null,
          new P4kItemStats.Tool(10.0, 12.0, 0.8, null, null),
          null,
          null);

  @Mock private GameItemWeaponModeRepository repository;

  private GameItemWeaponModeWriter writer;
  private GameItem item;

  @BeforeEach
  void setUp() {
    writer = new GameItemWeaponModeWriter(repository);
    item = new GameItem();
    item.setId(UUID.randomUUID());
  }

  private GameItemWeaponMode stored(int position, FireMode mode) {
    GameItemWeaponMode row = new GameItemWeaponMode();
    row.setGameItem(item);
    row.setPosition(position);
    row.setModeIndex(mode.modeIndex());
    row.setModeKind(mode.kind());
    row.setAmmunitionRole(mode.ammunitionRole());
    row.setPellets(mode.pellets());
    row.setDamagePerPellet(mode.damagePerPellet());
    row.setFireRate(mode.fireRate());
    if (mode.beam() != null) {
      row.setDamagePerSecond(mode.beam().damagePerSecond());
      row.setFullDamageRange(mode.beam().fullDamageRange());
      row.setZeroDamageRange(mode.beam().zeroDamageRange());
    }
    if (mode.tool() != null) {
      row.setHealthRepairRate(mode.tool().healthRepairRate());
      row.setDamageMapRepairRate(mode.tool().damageMapRepairRate());
      row.setMaterialEfficiency(mode.tool().materialEfficiency());
      row.setHealingDoseRate(mode.tool().healingDoseRate());
      row.setCollectionRate(mode.tool().collectionRate());
    }
    row.setP4kValueOrigin(ORIGIN);
    return row;
  }

  @Test
  void aToolBeam_storesItsValues_andAChangedValueRewritesTheEntry() {
    writer.write(item, List.of(REPAIR), ORIGIN, List.of());

    ArgumentCaptor<GameItemWeaponMode> saved = ArgumentCaptor.forClass(GameItemWeaponMode.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue())
        .extracting(
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getHealthRepairRate,
            GameItemWeaponMode::getDamageMapRepairRate,
            GameItemWeaponMode::getMaterialEfficiency,
            GameItemWeaponMode::getHealingDoseRate,
            GameItemWeaponMode::getCollectionRate)
        .containsExactly(WeaponFireModeKind.SALVAGE_REPAIR, 10.0, 12.0, 0.8, null, null);

    GameItemWeaponMode row = stored(0, REPAIR);
    FireMode healing =
        new FireMode(
            0,
            WeaponFireModeKind.HEALING,
            null,
            null,
            null,
            null,
            null,
            new P4kItemStats.Tool(null, null, null, 8.0, null),
            null,
            null);
    assertThat(writer.write(item, List.of(REPAIR), ORIGIN, List.of(row))).isFalse();
    assertThat(writer.write(item, List.of(healing), ORIGIN, List.of(row))).isTrue();
    assertThat(row)
        .extracting(
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getHealthRepairRate,
            GameItemWeaponMode::getHealingDoseRate)
        .containsExactly(WeaponFireModeKind.HEALING, null, 8.0);
  }

  @Test
  void aBeam_storesItsDamagePerSecondAndRangesAlone() {
    boolean changed = writer.write(item, List.of(BEAM), ORIGIN, List.of());

    assertThat(changed).isTrue();
    ArgumentCaptor<GameItemWeaponMode> saved = ArgumentCaptor.forClass(GameItemWeaponMode.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue())
        .extracting(
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getPellets,
            GameItemWeaponMode::getDamagePerPellet,
            GameItemWeaponMode::getFireRate,
            GameItemWeaponMode::getDamagePerSecond,
            GameItemWeaponMode::getFullDamageRange,
            GameItemWeaponMode::getZeroDamageRange)
        .containsExactly(WeaponFireModeKind.BEAM, null, null, null, 1750.0, 60.0, 180.0);
  }

  @Test
  void aChangedDamagePerSecond_isUpdatedInPlace() {
    GameItemWeaponMode beam = stored(0, BEAM);
    FireMode stronger =
        new FireMode(
            0,
            WeaponFireModeKind.BEAM,
            null,
            null,
            null,
            null,
            new Beam(2000.0, 60.0, 180.0),
            null,
            null,
            null);

    assertThat(writer.write(item, List.of(BEAM), ORIGIN, List.of(beam))).isFalse();
    assertThat(writer.write(item, List.of(stronger), ORIGIN, List.of(beam))).isTrue();
    assertThat(beam.getDamagePerSecond()).isEqualTo(2000.0);
    verifyNoInteractions(repository);
  }

  @Test
  void aChangedDamageRange_isUpdatedInPlace() {
    GameItemWeaponMode beam = stored(0, BEAM);
    FireMode farther =
        new FireMode(
            0,
            WeaponFireModeKind.BEAM,
            null,
            null,
            null,
            null,
            new Beam(1750.0, 60.0, 200.0),
            null,
            null,
            null);

    assertThat(writer.write(item, List.of(farther), ORIGIN, List.of(beam))).isTrue();
    assertThat(beam)
        .extracting(GameItemWeaponMode::getFullDamageRange, GameItemWeaponMode::getZeroDamageRange)
        .containsExactly(60.0, 200.0);
    verifyNoInteractions(repository);
  }

  @Test
  void anEntryThatNoLongerFiresABeam_dropsTheBeamValues() {
    GameItemWeaponMode beam = stored(0, BEAM);
    FireMode unstated =
        new FireMode(0, WeaponFireModeKind.BEAM, null, null, null, null, null, null, null, null);

    assertThat(writer.write(item, List.of(unstated), ORIGIN, List.of(beam))).isTrue();
    assertThat(beam)
        .extracting(
            GameItemWeaponMode::getDamagePerSecond,
            GameItemWeaponMode::getFullDamageRange,
            GameItemWeaponMode::getZeroDamageRange)
        .containsExactly(null, null, null);
    verifyNoInteractions(repository);
  }

  @Test
  void aNewWeapon_insertsEveryEntryInListOrder() {
    boolean changed = writer.write(item, List.of(PLASMA, SLUG, CHARGED), ORIGIN, List.of());

    assertThat(changed).isTrue();
    ArgumentCaptor<GameItemWeaponMode> saved = ArgumentCaptor.forClass(GameItemWeaponMode.class);
    verify(repository, times(3)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(
            GameItemWeaponMode::getGameItem,
            GameItemWeaponMode::getPosition,
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getAmmunitionRole,
            GameItemWeaponMode::getPellets,
            GameItemWeaponMode::getDamagePerPellet,
            GameItemWeaponMode::getFireRate,
            GameItemWeaponMode::getP4kValueOrigin)
        .containsExactly(
            tuple(
                item,
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.PRIMARY,
                8,
                5.75,
                385.0,
                ORIGIN),
            tuple(
                item,
                1,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.SECONDARY,
                1,
                50.0,
                200.0,
                ORIGIN),
            tuple(item, 2, WeaponFireModeKind.CHARGED, null, null, null, null, ORIGIN));
  }

  @Test
  void anUnchangedList_changesNothing() {
    List<GameItemWeaponMode> rows = List.of(stored(1, SLUG), stored(0, PLASMA));

    boolean changed = writer.write(item, List.of(PLASMA, SLUG), ORIGIN, rows);

    assertThat(changed).isFalse();
    verifyNoInteractions(repository);
  }

  @Test
  void aChangedEntry_isUpdatedInPlace() {
    GameItemWeaponMode plasma = stored(0, PLASMA);
    FireMode faster =
        new FireMode(
            0,
            WeaponFireModeKind.CONDITIONAL,
            WeaponAmmunitionRole.PRIMARY,
            8,
            5.75,
            400.0,
            null,
            null,
            null,
            null);

    boolean changed = writer.write(item, List.of(faster), ORIGIN, List.of(plasma));

    assertThat(changed).isTrue();
    assertThat(plasma.getFireRate()).isEqualTo(400.0);
    verifyNoInteractions(repository);
  }

  @Test
  void aChangedOriginAlone_updatesTheEntryInPlace() {
    GameItemWeaponMode plasma = stored(0, PLASMA);

    boolean changed =
        writer.write(item, List.of(PLASMA), P4kValueOrigin.ENCRYPTED, List.of(plasma));

    assertThat(changed).isTrue();
    assertThat(plasma.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(plasma.getFireRate()).isEqualTo(385.0);
    verifyNoInteractions(repository);
  }

  @Test
  void aShorterList_deletesTheSurplusEntries() {
    GameItemWeaponMode plasma = stored(0, PLASMA);
    GameItemWeaponMode slug = stored(1, SLUG);

    boolean changed = writer.write(item, List.of(PLASMA), ORIGIN, List.of(slug, plasma));

    assertThat(changed).isTrue();
    verify(repository).delete(slug);
    verifyNoMoreInteractions(repository);
  }

  @Test
  void anEmptyList_removesTheStoredEntries() {
    GameItemWeaponMode plasma = stored(0, PLASMA);

    assertThat(writer.write(item, List.of(), ORIGIN, List.of(plasma))).isTrue();

    verify(repository).delete(plasma);
  }

  @Test
  void aListTheCatalogueDoesNotConfirm_losesItsOrigin() {
    GameItemWeaponMode plasma = stored(0, PLASMA);

    assertThat(writer.write(item, List.of(PLASMA), null, List.of(plasma))).isTrue();

    assertThat(plasma.getP4kValueOrigin()).isNull();
    assertThat(plasma.getFireRate()).isEqualTo(385.0);
  }

  @Test
  void changedDetails_areUpdatedInPlace() {
    WeaponModeDetails details =
        new WeaponModeDetails(null, new WeaponBurst(3, 0.3), null, null, null, null);
    FireMode burst =
        new FireMode(0, WeaponFireModeKind.BURST, null, 1, 40.0, 900.0, null, null, null, details);
    GameItemWeaponMode row = stored(0, burst);

    assertThat(writer.write(item, List.of(burst), ORIGIN, List.of(row))).isTrue();
    assertThat(row.getDetails()).isEqualTo(details);
    assertThat(writer.write(item, List.of(burst), ORIGIN, List.of(row))).isFalse();
  }
}
