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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerImpactDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixOverviewService;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerExchangeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerWriteRefusedException;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionUnitRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaner rows and their reconciler end to end against Postgres (REQ-HANGAR-034…037): the grant
 * rule (one loaner of each type however many ships grant it, beside an own ship of that type, never
 * through a loaner, a hidden concept type granting too), the triggers of the members' writes and of
 * the catalogue, the write guard, the exchange's exclusions, the dry run and the export.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoanerReconcileIntegrationTest {

  private static final String TAG = "Loaners" + UUID.randomUUID().toString().substring(0, 8);

  /** The live time of the patch wipes here, before every other test's dated ships. */
  private static final Instant WIPE_LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");

  /** Two rows of concept ships and one of a game ship. */
  private static final String[][] FIRST = {
    {"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}, {"Mustang", "Arrow"}
  };

  @Autowired private ApplicationContext context;
  @Autowired private LoanerMatrixOverviewService overviews;
  @Autowired private HangarService hangarService;
  @Autowired private HangarExportSections exportSections;
  @Autowired private LoanerRowRepository loanerRows;
  @Autowired private LoanerExchangeRepository loanerFeedRows;
  @Autowired private ShipRepository shipRepository;
  @Autowired private ShipPatchWipe shipPatchWipe;
  @Autowired private LocationRepository locationRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private MissionRepository missionRepository;
  @Autowired private MissionUnitRepository missionUnitRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private NamedParameterJdbcTemplate namedJdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private LoanerMatrixFixture matrix;
  private HangarFixtures seed;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType hullC;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    matrix = LoanerMatrixFixture.reset(context);
    seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    hullD = seed.shipType("Hull D", false);
    hullE = seed.shipType("Hull E", false);
    mustang = seed.shipType("Mustang", true);
    polaris = seed.shipType("Polaris", true);
    mole = seed.shipType("Mole", true);
    hullC = seed.shipType("Hull C", true);
    arrow = seed.shipType("Arrow", true);
  }

  @Test
  void theFirstRevisionGivesOneLoanerOfEachTypeBesideAnOwnShip_andTellsTheMemberOnce() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, kraken);
    Ship ownPolaris = seed.ship(ada, polaris);
    Location home = location();
    homeLocation(ada, home);
    double before = changes("revision", "added");

    LoanerChangeCounts.countedAtCommit(() -> {
      applyFirst();
      assertThat(changes("revision", "added")).as("before the commit").isEqualTo(before);
    });

    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(shipRepository.findById(ownPolaris.getId()))
        .as("an own ship of a loaner's type stays beside the loaner")
        .isPresent();
    assertThat(
            jdbc.queryForList(
                "SELECT name, insurance, fitted, location_id, pledge_id, origin_locked FROM ship"
                    + " WHERE owner_id = ? AND origin = 'LOANER'",
                ada.getId()))
        .hasSize(2)
        .allSatisfy(row -> {
          assertThat(row.get("name")).isNull();
          assertThat(row.get("insurance")).isNull();
          assertThat(row.get("fitted")).isEqualTo(false);
          assertThat(row.get("location_id")).isEqualTo(home.getId());
          assertThat(row.get("pledge_id")).isNull();
          assertThat(row.get("origin_locked")).isEqualTo(false);
        });
    assertThat(catalogueNotices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("markCode", "CONCEPT_SHIP_LOANERS_ADDED")
              .containsEntry("conceptShips", kraken.getName())
              .containsEntry("loanersAdded", mole.getName() + ", " + polaris.getName())
              .containsEntry("loanersRemoved", "");
        });
    assertThat(reconciled(ada))
        .singleElement()
        .isEqualTo(
            "trigger=REVISION added="
                + sorted(polaris.getId(), mole.getId())
                + " removed= detachedUnits=0");
    assertThat(revisionApplied())
        .last()
        .satisfies(
            details -> assertThat(details).endsWith("members=1 loanersAdded=2 loanersRemoved=0"));
    assertThat(changes("revision", "added") - before).isEqualTo(2.0);
  }

  @Test
  void aHiddenConceptTypeKeepsGranting_andALoanerNeverGrantsALoaner() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    User bob = seed.user("bob");
    seed.ship(bob, hullD);
    loanerRows.insertLoaner(
        UUID.randomUUID(), bob.getId(), kraken.getId(), null, null, "{}", Instant.now());
    jdbc.update("UPDATE ship_type SET hidden = TRUE WHERE id = ?", kraken.getId());

    applyFirst();

    assertThat(loanerTypes(ada))
        .as("hiding governs only the pickers")
        .containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(loanerTypes(bob))
        .as("a loaner of a granting type grants nothing and ends; his Hull D grants the Hull C")
        .containsExactly(hullC.getId());
  }

  @Test
  void theMembersOwnWritesBringTheirLoanersInLine_withoutACatalogueNotice() {
    applyFirst();
    events.clear();
    User carol = seed.user("carol");

    Ship hull = hangarService.addShip(carol.getId(), request(hullD, null));

    assertThat(loanerTypes(carol)).containsExactly(hullC.getId());
    assertThat(reconciled(carol)).singleElement().asString().startsWith("trigger=SHIP_WRITE");

    hangarService.updateShip(carol.getId(), hull.getId(), retype(hull, arrow));

    assertThat(loanerTypes(carol)).as("a retype away from the granting type ends it").isEmpty();

    hangarService.addShip(carol.getId(), request(kraken, null));
    hangarService.addShip(carol.getId(), request(hullE, null));
    assertThat(loanerTypes(carol)).hasSize(3);

    hangarService.deleteAllShipsForUser(carol.getId());

    assertThat(loanerTypes(carol)).as("„Hangar leeren“ takes the loaners with the ships").isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'HANGAR_EMPTIED'"
                    + " AND target_user_id = ?",
                String.class,
                carol.getId()))
        .as("the summary counts the member's own ships, not the loaners")
        .startsWith("ships=3 ");
    assertThat(catalogueNotices()).isEmpty();
  }

  @Test
  void aLoanerTakesOnlyTheWritesItTakes() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    applyFirst();
    Ship loaner = loaner(ada, polaris);
    long version = Objects.requireNonNull(loaner.getVersion());

    assertThatThrownBy(() ->
            hangarService.updateShip(
                ada.getId(),
                loaner.getId(),
                new ShipRequestDto(
                    "Name", polaris.getId(), null, null, false, version, null, null)))
        .isInstanceOf(LoanerWriteRefusedException.class);
    assertThatThrownBy(() ->
            hangarService.updateShip(
                ada.getId(),
                loaner.getId(),
                new ShipRequestDto(null, polaris.getId(), "LTI", null, false, version, null, null)))
        .isInstanceOf(LoanerWriteRefusedException.class);
    assertThatThrownBy(() ->
            hangarService.updateShip(
                ada.getId(),
                loaner.getId(),
                new ShipRequestDto(null, mole.getId(), null, null, false, version, null, null)))
        .isInstanceOf(LoanerWriteRefusedException.class);
    assertThatThrownBy(() ->
            hangarService.updateShip(
                ada.getId(),
                loaner.getId(),
                new ShipRequestDto(
                    null, polaris.getId(), null, null, false, version, null, ShipOrigin.PLEDGE)))
        .isInstanceOf(LoanerWriteRefusedException.class);
    assertThatThrownBy(() -> hangarService.deleteShip(ada.getId(), loaner.getId()))
        .isInstanceOf(LoanerWriteRefusedException.class);

    hangarService.updateShip(
        ada.getId(),
        loaner.getId(),
        new ShipRequestDto(null, polaris.getId(), null, null, true, version, null, null));

    entityManager.flush();
    assertThat(
            jdbc.queryForObject(
                "SELECT fitted FROM ship WHERE id = ?", Boolean.class, loaner.getId()))
        .as("its fitted mark is the member's")
        .isTrue();
  }

  @Test
  void aLoanerThatEndsLeavesItsMissionUnitWithTheCauseLoanerEnded_andTheMemberIsTold() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    applyFirst();
    Ship loaner = loaner(ada, polaris);
    Mission planned = mission("PLANNED");
    UUID unit = unit(planned, loaner);
    events.clear();

    matrix.ignoreLoaner("Polaris");

    assertThat(loanerTypes(ada)).containsExactly(mole.getId());
    assertThat(
            jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit))
        .isNull();
    assertThat(notices(NotificationEventType.HANGAR_SHIP_LEFT_MISSION))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("causeCode", "LOANER_ENDED")
                .containsEntry("shipType", polaris.getName()));
    assertThat(catalogueNotices())
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("markCode", "LOANERS_REMOVED")
                .containsEntry("loanersRemoved", polaris.getName()));
    assertThat(reconciled(ada))
        .last()
        .isEqualTo("trigger=MAPPING added= removed=" + polaris.getId() + " detachedUnits=1");
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_LOANER_TEXT_IGNORED'"
                    + " ORDER BY occurred_at DESC LIMIT 1",
                String.class))
        .endsWith("members=1 loanersAdded=0 loanersRemoved=1");
  }

  @Test
  void theDryRunOfAWaitingRevisionEqualsWhatApplyingItDoes() {
    User ada = seed.user("ada");
    seed.ship(ada, hullD);
    User bob = seed.user("bob");
    seed.ship(bob, kraken);
    applyFirst();
    Ship adasHullC = loaner(ada, hullC);
    unit(mission("PLANNED"), adasHullC);

    UUID waiting = matrix.keep(new String[][] {{"Kraken", "Polaris, Mole, Arrow"}});

    LoanerImpactDto impact = Objects.requireNonNull(overviews.overview().pending()).impact();
    assertThat(impact.members()).isEqualTo(2);
    assertThat(impact.loanersAdded()).as("Bob's Arrow").isEqualTo(1);
    assertThat(impact.loanersRemoved()).as("Ada's Hull C").isEqualTo(1);
    assertThat(impact.removedAssigned()).isEqualTo(1);
    assertThat(loanerTypes(bob)).as("the dry run writes nothing").hasSize(2);

    matrix.applyPastThreshold(waiting);

    assertThat(revisionApplied())
        .last()
        .satisfies(details ->
            assertThat(details)
                .endsWith(
                    "members="
                        + impact.members()
                        + " loanersAdded="
                        + impact.loanersAdded()
                        + " loanersRemoved="
                        + impact.loanersRemoved()));
    assertThat(loanerTypes(ada)).isEmpty();
    assertThat(loanerTypes(bob))
        .containsExactlyInAnyOrder(polaris.getId(), mole.getId(), arrow.getId());
  }

  @Test
  void theExchangeShipReadsAndTheMassChangeDenominatorNeverSeeALoaner() {
    User ada = seed.user("ada");
    Ship own = seed.ship(ada, kraken);
    applyFirst();
    Ship loaner = loaner(ada, polaris);

    assertThat(
            shipRepository.findExchangeShips(
                ada.getId(), new UUID(0, 0), org.springframework.data.domain.PageRequest.of(0, 10)))
        .extracting(ShipRepository.ExchangeShipRow::id)
        .containsExactly(own.getId());
    assertThat(shipRepository.countOwnedBy(ada.getId())).isEqualTo(1);
    assertThat(shipRepository.lockOwnedById(loaner.getId(), ada.getId())).isEmpty();
    assertThat(shipRepository.isLoanerOf(loaner.getId(), ada.getId())).isTrue();
    assertThat(shipRepository.isLoanerOf(own.getId(), ada.getId())).isFalse();
    entityManager.flush();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_change WHERE resource = 'SHIP' AND entity_key = ?",
                Long.class,
                loaner.getId().toString()))
        .as("the ship feed logs no loaner row")
        .isZero();
  }

  @Test
  void theExportCarriesTheLoanersWithTheirGrantingTypes_apartFromTheOwnShips() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    applyFirst();
    entityManager.flush();
    Map<String, String> statements =
        exportSections.sections().stream()
            .collect(
                Collectors.toMap(
                    PersonalDataExportSection.Section::key,
                    PersonalDataExportSection.Section::sql));

    List<Map<String, Object>> loaners =
        namedJdbc.queryForList(statements.get("hangarLoaners"), Map.of("userId", ada.getId()));
    List<Map<String, Object>> ships =
        namedJdbc.queryForList(statements.get("hangar"), Map.of("userId", ada.getId()));

    assertThat(loaners)
        .extracting(row -> row.get("loaner_type"))
        .containsExactlyInAnyOrder(polaris.getName(), mole.getName());
    assertThat(loaners)
        .allSatisfy(row -> assertThat(row.get("granted_by")).isEqualTo(kraken.getName()));
    assertThat(ships).extracting(row -> row.get("ship_type")).containsExactly(kraken.getName());
  }

  @Test
  void aNewLoanerKeepsItsGrantingTypes_andEntersTheLoanerFeedOnce() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, hullD);

    applyFirst();

    assertThat(grantingTypes(ada, polaris)).containsExactly(kraken.getId());
    assertThat(grantingTypes(ada, hullC)).containsExactly(hullD.getId());
    assertThat(loanerFeed(ada))
        .as("each new loaner once, under LOANER and never under SHIP")
        .containsExactlyInAnyOrder(
            loaner(ada, polaris).getId().toString(),
            loaner(ada, mole).getId().toString(),
            loaner(ada, hullC).getId().toString());
  }

  @Test
  void aShipWriteThatChangesALoanersGrantingTypesBringsOnlyThatLoanerIntoTheFeed() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    Ship firstHull = seed.ship(ada, hullD);
    applyFirst();
    UUID hullCLoaner = loaner(ada, hullC).getId();
    int before = loanerFeed(ada).size();

    hangarService.addShip(ada.getId(), request(hullE, null));

    assertThat(grantingTypes(ada, hullC)).containsExactlyInAnyOrder(hullD.getId(), hullE.getId());
    assertThat(loanerFeed(ada).subList(before, loanerFeed(ada).size()))
        .containsExactly(hullCLoaner.toString());

    int afterAdd = loanerFeed(ada).size();
    hangarService.addShip(ada.getId(), request(hullD, null));

    assertThat(loanerFeed(ada))
        .as("a second ship of a type already granting changes no granting type")
        .hasSize(afterAdd);

    hangarService.deleteShip(ada.getId(), firstHull.getId());
    hangarService.deleteShip(
        ada.getId(),
        Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin <>"
                    + " 'LOANER'",
                UUID.class,
                ada.getId(),
                hullD.getId())));

    assertThat(grantingTypes(ada, hullC)).containsExactly(hullE.getId());
    assertThat(loanerFeed(ada).subList(afterAdd, loanerFeed(ada).size()))
        .containsExactly(hullCLoaner.toString());
  }

  @Test
  void aMappingEditThatChangesTheGrantingTypesBringsTheLoanersIntoTheFeed() {
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    seed.ship(ada, hullD);
    seed.ship(ada, hullE);
    applyFirst();
    assertThat(grantingTypes(ada, hullC)).containsExactlyInAnyOrder(hullD.getId(), hullE.getId());
    int before = loanerFeed(ada).size();

    matrix.mapShip("Hull D, E", hullD);

    assertThat(grantingTypes(ada, hullC)).containsExactly(hullD.getId());
    assertThat(grantingTypes(ada, polaris)).containsExactly(kraken.getId());
    assertThat(loanerFeed(ada).subList(before, loanerFeed(ada).size()))
        .containsExactly(loaner(ada, hullC).getId().toString());
  }

  @Test
  void aPatchWipeOfTheGrantingInGameShipsEndsTheirLoaners_butAPledgedShipKeepsItsOwn() {
    User carol = seed.user("carol");
    Ship carolsHull = seed.ship(carol, hullD);
    User ada = seed.user("ada");
    seed.ship(ada, kraken);
    Ship adasKraken = seed.ship(ada, kraken);
    applyFirst();
    assertThat(loanerTypes(carol)).containsExactly(hullC.getId());
    boughtInGameBeforeTheWipe(carolsHull);
    boughtInGameBeforeTheWipe(adasKraken);

    shipPatchWipe.wipe(WIPE_LIVE_AT, UUID.randomUUID(), "0.1");

    assertThat(shipRepository.findById(carolsHull.getId())).isEmpty();
    assertThat(loanerTypes(carol)).as("the wiped Hull D's loaner ends with it").isEmpty();
    assertThat(reconciled(carol)).last().asString().startsWith("trigger=PATCH_CHANGE");
    assertThat(loanerTypes(ada))
        .as("her pledged Kraken still grants the loaners the wiped one granted too")
        .containsExactlyInAnyOrder(polaris.getId(), mole.getId());
  }

  /** Keeps the first revision and resolves every text of it, the Arrow last, so it applies. */
  private void applyFirst() {
    matrix.apply(
        FIRST,
        Map.of(
            "Kraken", List.of(kraken),
            "Hull D, E", List.of(hullD, hullE),
            "Mustang", List.of(mustang),
            "Polaris", List.of(polaris),
            "Mole", List.of(mole),
            "Hull C", List.of(hullC),
            "Arrow", List.of(arrow)));
  }

  /**
   * Marks a ship as bought in-game, with its origin open, before {@link #WIPE_LIVE_AT}, so a patch
   * wipe selects it.
   *
   * @param ship the ship
   */
  private void boughtInGameBeforeTheWipe(@NotNull Ship ship) {
    entityManager.flush();
    jdbc.update(
        "UPDATE ship SET origin = 'IN_GAME', origin_locked = FALSE, created_at = ? WHERE id = ?",
        Timestamp.from(WIPE_LIVE_AT.minusSeconds(86_400)),
        ship.getId());
    entityManager.clear();
  }

  private List<UUID> loanerTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        member.getId());
  }

  private Ship loaner(@NotNull User member, @NotNull ShipType type) {
    entityManager.flush();
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin = 'LOANER'",
            UUID.class,
            member.getId(),
            type.getId());
    entityManager.clear();
    return shipRepository.findById(Objects.requireNonNull(id)).orElseThrow();
  }

  private List<UUID> grantingTypes(@NotNull User member, @NotNull ShipType type) {
    entityManager.flush();
    entityManager.clear();
    return loanerFeedRows
        .findExchangeLoanersByIds(member.getId(), List.of(loaner(member, type).getId()))
        .stream()
        .flatMap(row -> Objects.requireNonNull(row.grantingTypeIds()).stream())
        .toList();
  }

  private List<String> loanerFeed(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT entity_key FROM exchange_change WHERE user_id = ? AND resource = 'LOANER'"
            + " ORDER BY seq",
        String.class,
        member.getId());
  }

  private List<String> reconciled(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
            + " AND target_user_id = ? ORDER BY occurred_at",
        String.class,
        member.getId());
  }

  private List<String> revisionApplied() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_LOANER_REVISION_APPLIED'"
            + " ORDER BY occurred_at",
        String.class);
  }

  private double changes(@NotNull String trigger, @NotNull String change) {
    return meterRegistry
        .get(HangarMetricNames.LOANER_CHANGES)
        .tag(HangarMetricNames.TAG_TRIGGER, trigger)
        .tag(HangarMetricNames.TAG_CHANGE, change)
        .counter()
        .count();
  }

  private List<NoticeEvent> catalogueNotices() {
    return notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE);
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private static String sorted(@NotNull UUID... ids) {
    return Stream.of(ids).map(UUID::toString).sorted().collect(Collectors.joining(","));
  }

  private static ShipRequestDto request(@NotNull ShipType type, @Nullable Long version) {
    return new ShipRequestDto(
        null, type.getId(), "LTI", null, false, version, null, ShipOrigin.PLEDGE);
  }

  private static ShipRequestDto retype(@NotNull Ship ship, @NotNull ShipType type) {
    return new ShipRequestDto(
        null, type.getId(), "LTI", null, false, ship.getVersion(), null, ShipOrigin.PLEDGE);
  }

  private Location location() {
    City city = new City();
    city.setName(TAG + " City");
    Location location = TestPlaces.onOwnObject(new Location(), jdbc);
    location.setName(TAG + " Home");
    location.setCity(cityRepository.saveAndFlush(city));
    return locationRepository.saveAndFlush(location);
  }

  private void homeLocation(@NotNull User member, @NotNull Location location) {
    jdbc.update(
        "INSERT INTO member_home_location (user_id, location_id, version) VALUES (?, ?, 1)",
        member.getId(),
        location.getId());
  }

  private Mission mission(@NotNull String status) {
    Mission mission = new Mission();
    mission.setName(TAG + " " + status);
    mission.setStatus(status);
    mission.setIsInternal(false);
    return missionRepository.save(mission);
  }

  private UUID unit(@NotNull Mission mission, @NotNull Ship ship) {
    MissionUnit unit = new MissionUnit();
    unit.setMission(mission);
    unit.setName(TAG + " unit");
    unit.setShipType(entityManager.getReference(ShipType.class, ship.getShipType().getId()));
    unit.setShip(entityManager.getReference(Ship.class, ship.getId()));
    UUID id = missionUnitRepository.save(unit).getId();
    entityManager.flush();
    entityManager.clear();
    return id;
  }
}
