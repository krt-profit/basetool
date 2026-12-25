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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.StringNode;

/** The corrections the catalogue exchange marks on its rows (REQ-CATX-015). */
@ExtendWith(MockitoExtension.class)
class CatalogueCorrectionReaderServiceTest {

  private static final UUID RECORD = UUID.fromString("8f1e2d3c-4b5a-4697-8a1b-2c3d4e5f6a7b");
  private static final UUID OTHER_RECORD = UUID.fromString("1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e");
  private static final UUID RUN = UUID.fromString("0e3c58b0-4a77-4f42-9d55-3a7c2b0f6a10");
  private static final Validator VALIDATOR =
      Validation.buildDefaultValidatorFactory().getValidator();
  private static final Instant MADE = Instant.parse("2026-12-10T08:00:00Z");

  @Mock private P4kCorrectionRepository corrections;
  @Mock private P4kImportRunRepository runs;

  @Test
  void anAppliedCuratorCorrectionCarriesItsAddressRawValueReasonsEvidenceAndBuild() {
    P4kCorrection correction =
        correction(RECORD, "stats.shield.maxHealth", null, P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue("1500.5");
    correction.setRawValue("1250.5");
    correction.setLastSeenRawValue("1250.5");
    correction.setReasonDe("Der Wert ist im Spiel höher.");
    correction.setReasonEn("The value is higher in game.");
    correction.setEvidenceUrl("https://example.org/evidence");
    correction.setCreatedBy(UUID.randomUUID());
    givenLive(P4kKind.ITEM, correction);
    givenRun();

    Map<UUID, List<CatalogueCorrection>> applied = read(CatalogueCorrectionReader.Kind.ITEM);

    assertThat(applied).containsOnlyKeys(RECORD);
    assertThat(applied.get(RECORD))
        .containsExactly(
            new CatalogueCorrection(
                "stats.shield.maxHealth",
                null,
                DoubleNode.valueOf(1250.5),
                MADE,
                CatalogueCorrection.State.ACTIVE,
                CatalogueCorrection.Source.CURATOR,
                "Der Wert ist im Spiel höher.",
                "The value is higher in game.",
                "https://example.org/evidence",
                new CatalogueCorrection.Build("4.4.0-live.13220821", 13_220_821L)));
  }

  @Test
  void theShipKindReadsTheCorrectionsOfTheP4kShipRecords() {
    P4kCorrection correction = correction(RECORD, "mass", null, P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue("46000.0");
    correction.setRawValue("45600.0");
    correction.setLastSeenRawValue("45600.0");
    givenLive(P4kKind.SHIP, correction);
    givenRun();

    Map<UUID, List<CatalogueCorrection>> applied = read(CatalogueCorrectionReader.Kind.SHIP);

    assertThat(applied).containsOnlyKeys(RECORD);
    assertThat(applied.get(RECORD).getFirst().exportPath()).isEqualTo("mass");
  }

  @Test
  void theStarmapObjectKindReadsTheCorrectionsOfTheP4kStarmapRecords() {
    P4kCorrection correction = correction(RECORD, "type", null, P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue("\"Station\"");
    correction.setRawValue("\"Outpost\"");
    correction.setLastSeenRawValue("\"Outpost\"");
    givenLive(P4kKind.STARMAP_OBJECT, correction);
    givenRun();

    Map<UUID, List<CatalogueCorrection>> applied =
        read(CatalogueCorrectionReader.Kind.STARMAP_OBJECT);

    assertThat(applied).containsOnlyKeys(RECORD);
    assertThat(applied.get(RECORD).getFirst().exportPath()).isEqualTo("type");
  }

  @Test
  void theShopKindReadsTheCorrectionsOfTheP4kShopRecords() {
    P4kCorrection correction = correction(RECORD, "brand", null, P4kCorrectionSource.CURATOR);
    correction.setKind(P4kKind.SHOP);
    correction.setCorrectedValue("\"TDD\"");
    correction.setRawValue("\"Tdd\"");
    correction.setLastSeenRawValue("\"Tdd\"");
    givenLive(P4kKind.SHOP, correction);
    givenRun();

    Map<UUID, List<CatalogueCorrection>> applied = read(CatalogueCorrectionReader.Kind.SHOP);

    assertThat(applied).containsOnlyKeys(RECORD);
    assertThat(applied.get(RECORD).getFirst().exportPath()).isEqualTo("brand");
  }

  @Test
  void aRawValueOtherThanTheOneTheCuratorCorrectedIsRawChanged() {
    P4kCorrection correction = correction(RECORD, "type", null, P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue("\"PowerPlant\"");
    correction.setRawValue("\"Cooler\"");
    correction.setLastSeenRawValue("\"Radar\"");
    givenLive(P4kKind.ITEM, correction);
    givenRun();

    CatalogueCorrection marker = read(CatalogueCorrectionReader.Kind.ITEM).get(RECORD).getFirst();

    assertThat(marker.state()).isEqualTo(CatalogueCorrection.State.RAW_CHANGED);
    assertThat(marker.raw()).isEqualTo(StringNode.valueOf("Radar"));
  }

  @Test
  void aCuratorCorrectionWinsOverAnScmdbOneOnTheSameAddress() {
    P4kCorrection scmdb = correction(RECORD, "type", null, P4kCorrectionSource.SCMDB);
    scmdb.setReasonEn("scmdb note");
    P4kCorrection curator = correction(RECORD, "type", null, P4kCorrectionSource.CURATOR);
    P4kCorrection scmdbElsewhere = correction(RECORD, "subType", null, P4kCorrectionSource.SCMDB);
    givenLive(P4kKind.ITEM, scmdb, curator, scmdbElsewhere);
    givenRun();

    List<CatalogueCorrection> markers = read(CatalogueCorrectionReader.Kind.ITEM).get(RECORD);

    assertThat(markers)
        .extracting(CatalogueCorrection::exportPath, CatalogueCorrection::source)
        .containsExactly(
            tuple("subType", CatalogueCorrection.Source.SCMDB),
            tuple("type", CatalogueCorrection.Source.CURATOR));
    assertThat(markers.getFirst().reasonDe()).isNull();
  }

  @Test
  void aCorrectionTheExportFixedOrWhosePathReachesNothingIsLeftOut() {
    P4kCorrection fixed = correction(RECORD, "type", null, P4kCorrectionSource.CURATOR);
    fixed.setLastSeenRawValue(fixed.getCorrectedValue());
    P4kCorrection missing = correction(RECORD, "subType", null, P4kCorrectionSource.CURATOR);
    missing.setLastSeenRawValue(null);
    givenLive(P4kKind.ITEM, fixed, missing);

    assertThat(read(CatalogueCorrectionReader.Kind.ITEM)).isEmpty();
  }

  @Test
  void aRawValueThatIsNoPlainJsonValueIsLeftOut() {
    P4kCorrection record = correction(RECORD, "ports.ports[0]", null, P4kCorrectionSource.CURATOR);
    record.setLastSeenRawValue("{\"name\":\"hardpoint\"}");
    P4kCorrection cleared = correction(OTHER_RECORD, "grade", null, P4kCorrectionSource.CURATOR);
    cleared.setCorrectedValue("2");
    cleared.setLastSeenRawValue("null");
    givenLive(P4kKind.ITEM, record, cleared);
    givenRun();

    Map<UUID, List<CatalogueCorrection>> applied = read(CatalogueCorrectionReader.Kind.ITEM);

    assertThat(applied).containsOnlyKeys(OTHER_RECORD);
    assertThat(applied.get(OTHER_RECORD).getFirst().raw()).isEqualTo(NullNode.getInstance());
  }

  @Test
  void correctionsOfOneRecordAreOrderedByPathAndIndex() {
    P4kCorrection second = correction(RECORD, "tags.tags", 2, P4kCorrectionSource.CURATOR);
    P4kCorrection first = correction(RECORD, "tags.tags", 0, P4kCorrectionSource.CURATOR);
    P4kCorrection mass = correction(RECORD, "mass", null, P4kCorrectionSource.CURATOR);
    givenLive(P4kKind.MANUFACTURER, second, first, mass);
    givenRun();

    assertThat(read(CatalogueCorrectionReader.Kind.MANUFACTURER).get(RECORD))
        .extracting(CatalogueCorrection::exportPath, CatalogueCorrection::index)
        .containsExactly(tuple("mass", null), tuple("tags.tags", 0), tuple("tags.tags", 2));
  }

  @Test
  void aCorrectionWhoseRunIsGoneHasNoConfirmedBuild() {
    givenLive(P4kKind.ITEM, correction(RECORD, "type", null, P4kCorrectionSource.CURATOR));
    when(runs.findAllById(anyIterable())).thenReturn(List.of());

    assertThat(read(CatalogueCorrectionReader.Kind.ITEM).get(RECORD).getFirst().confirmedBuild())
        .isNull();
  }

  @Test
  void aCorrectedGameTextOrAnAddressTheModelNoLongerResolvesIsLeftOut() {
    P4kCorrection description =
        correction(RECORD, "description.en", null, P4kCorrectionSource.CURATOR);
    P4kCorrection stale = correction(RECORD, "noSuchField", null, P4kCorrectionSource.CURATOR);
    P4kCorrection displayName = correction(RECORD, "name.en", null, P4kCorrectionSource.CURATOR);
    givenLive(P4kKind.ITEM, description, stale, displayName);
    givenRun();

    assertThat(read(CatalogueCorrectionReader.Kind.ITEM).get(RECORD))
        .extracting(CatalogueCorrection::exportPath)
        .containsExactly("name.en");
  }

  private Map<UUID, List<CatalogueCorrection>> read(CatalogueCorrectionReader.Kind kind) {
    JsonMapper mapper = JsonMapper.builder().build();
    return new CatalogueCorrectionReaderService(
            corrections, runs, new P4kCorrectionValues(mapper, VALIDATOR), mapper)
        .appliedCorrections(kind);
  }

  private void givenLive(P4kKind kind, P4kCorrection... live) {
    when(corrections.findByKindAndLiftedAtIsNullAndLastAppliedRunIdIsNotNull(kind))
        .thenReturn(List.of(live));
  }

  private void givenRun() {
    P4kImportRun run = new P4kImportRun();
    run.setId(RUN);
    run.setBuildVersion("4.4.0-live.13220821");
    run.setChangeNumber(13_220_821L);
    when(runs.findAllById(anyIterable())).thenReturn(List.of(run));
  }

  private static P4kCorrection correction(
      UUID record, String path, Integer index, P4kCorrectionSource source) {
    P4kCorrection correction = new P4kCorrection();
    correction.setId(UUID.randomUUID());
    correction.setKind(P4kKind.ITEM);
    correction.setRecordGuid(record);
    correction.setFieldPath(path);
    correction.setListIndex(index);
    correction.setSource(source);
    correction.setCorrectedValue("\"corrected\"");
    correction.setLastSeenRawValue("\"raw\"");
    correction.setLastAppliedRunId(RUN);
    correction.setCreatedAt(MADE);
    return correction;
  }
}
