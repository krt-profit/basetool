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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Ship / vehicle catalogue entry, synced from UEX and SC Wiki.
 *
 * <p>The UEX vehicle sync fills the capability flags, dimensions, URLs and the cross-source keys
 * {@link #externalUuid} / {@link #uexVehicleId}; descriptions ({@link #descriptionEn}, {@link
 * #descriptionDe}) come only from the SC Wiki sync and the P4K import. Wiki-side columns are
 * nullable. On a row with a P4K GUID the P4K import leads the class name, manufacturer, name, crew
 * size, role, career, mass, hull health, size, vehicle kind, fuel capacity, insurance facts and,
 * when every cargo grid was read, the cargo (REQ-P4K-031); only the P4K import writes the fuel.
 */
@Entity
@Getter
@Setter
@ToString(exclude = "manufacturer")
@NoArgsConstructor
@AllArgsConstructor
public class ShipType extends AbstractEntity<UUID> implements P4kKeyedRow {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Column(nullable = false, unique = true)
  private String name;

  /**
   * The German name, written by the P4K import only (REQ-P4K-023); pages in German show it, and
   * search and matching run on {@link #name}.
   */
  @Column(name = "name_de")
  @Nullable
  private String nameDe;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "manufacturer_id")
  @Nullable
  private Manufacturer manufacturer;

  /**
   * Normal cargo capacity in SCU; fractional for small vehicles (UEX serves e.g. 0.8). A row the
   * P4K never confirmed the freight of may hold the installed total here, so readers take {@link
   * #cargoCapacityScu()}.
   */
  @Column(precision = 10, scale = 3)
  private BigDecimal scu;

  /**
   * The normal cargo hold in SCU from the P4K catalogue, without the storage of workbenches and of
   * mined material (REQ-P4K-031); confirmed only while {@link #freightComplete} is {@code true}.
   */
  @Column(name = "freight_scu", precision = 10, scale = 3)
  @Nullable
  private BigDecimal freightScu;

  /**
   * Whether {@link #freightScu} is confirmed: {@code false} while the P4K catalogue has only stated
   * an incomplete freight, {@code null} when it has not stated one.
   */
  @Column(name = "freight_complete")
  @Nullable
  private Boolean freightComplete;

  /**
   * The capacity in SCU of every cargo grid the default loadout mounts, workbenches and mining
   * storage included; never a planning capacity.
   */
  @Column(name = "installed_scu", precision = 10, scale = 3)
  @Nullable
  private BigDecimal installedScu;

  /** The storage of workbenches and fabricators in SCU, {@code null} when unknown. */
  @Column(name = "crafting_scu", precision = 10, scale = 3)
  @Nullable
  private BigDecimal craftingScu;

  /** The storage of mined material in SCU, {@code null} when unknown. */
  @Column(name = "mining_scu", precision = 10, scale = 3)
  @Nullable
  private BigDecimal miningScu;

  private boolean hidden = false;

  /** In-game RSI asset UUID. Shared with SC Wiki; the cross-source join key. */
  @Column(name = "external_uuid", unique = true)
  private UUID externalUuid;

  /** UEX integer vehicle id (1, 2, …). Fastest re-resolution key on subsequent UEX syncs. */
  @Column(name = "uex_vehicle_id", unique = true)
  private Integer uexVehicleId;

  /** UEX kebab-case slug (e.g. {@code "100i"}). */
  @Column(name = "uex_slug")
  private String uexSlug;

  /** SC Wiki kebab-case slug (e.g. {@code "orig-100i"}). R4 writes. */
  @Column(name = "scwiki_slug")
  private String scwikiSlug;

  /** Full marketing name (e.g. {@code "Origin 100i"}). */
  @Column(name = "name_full")
  private String nameFull;

  /** Wiki's game name field (R4). */
  @Column(name = "game_name")
  private String gameName;

  /** RSI engine class name (R4). */
  @Column(name = "class_name")
  @Nullable
  private String className;

  /** Minimum crew complement, from UEX; never above {@link #crewMax}. */
  @Column(name = "crew_min")
  @Nullable
  private Integer crewMin;

  /** Maximum crew complement. */
  @Column(name = "crew_max")
  @Nullable
  private Integer crewMax;

  /** Hull mass (kg). */
  @Column(name = "mass")
  private Double mass;

  /** Hull + loadout mass (kg). */
  @Column(name = "mass_total")
  private Double massTotal;

  /** Width (m). */
  @Column(name = "width")
  private Double width;

  /** Height (m). */
  @Column(name = "height")
  private Double height;

  /** Length (m). {@code length} is reserved in SQL hence the {@code _m} suffix. */
  @Column(name = "length_m")
  private Double lengthM;

  /**
   * Landing pad size class ({@code "XS"} / {@code "S"} / {@code "M"} / {@code "L"} / {@code "XL"}).
   */
  @Column(name = "pad_type", length = 8)
  private String padType;

  /** The quantum fuel capacity of the default loadout's quantum fuel tanks, in SCU. */
  @Column(name = "fuel_quantum")
  private Double fuelQuantum;

  /** The hydrogen fuel capacity of the default loadout's hydrogen fuel tanks, in SCU. */
  @Column(name = "fuel_hydrogen")
  private Double fuelHydrogen;

  /** Wiki game build that supplied the vehicle enrichment. */
  @Column(name = "scwiki_game_version_seen", length = 100)
  private String scwikiGameVersionSeen;

  /** Vehicle internal inventory in SCU. */
  @Column(name = "vehicle_inventory_scu")
  private Double vehicleInventoryScu;

  /** Mining vehicle ore capacity. */
  @Column(name = "ore_capacity")
  private Double oreCapacity;

  /** SCU container sizes the vehicle can carry, in UEX order; {@code null} when UEX lists none. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "container_sizes", columnDefinition = "integer[]")
  @Nullable
  private List<Integer> containerSizes;

  /** Highest medical service tier this vehicle can provide. */
  @Column(name = "max_medical_tier")
  private Integer maxMedicalTier;

  /** Hull health points. */
  @Column(name = "health")
  private Double health;

  /** Shield health points. */
  @Column(name = "shield_hp")
  private Double shieldHp;

  /** English role label from the P4K catalogue, e.g. {@code Light Freight} (REQ-P4K-031). */
  @Column(name = "role")
  @Nullable
  @GameText
  private String role;

  /** English career label from the P4K catalogue, e.g. {@code Transporter} (REQ-P4K-031). */
  @Column(name = "career")
  @Nullable
  @GameText
  private String career;

  /** The item size of the ship's attach definition from the P4K catalogue (REQ-P4K-031). */
  @Column(name = "size_class")
  @Nullable
  private Integer sizeClass;

  /** Spaceship or ground vehicle, from the P4K catalogue (REQ-P4K-031). */
  @Enumerated(EnumType.STRING)
  @Column(name = "vehicle_kind", length = 16)
  @Nullable
  private ShipVehicleKind vehicleKind;

  /**
   * The tags the vehicle gives its own loadout ports, from the P4K catalogue (REQ-P4K-102); empty
   * when it declares none, {@code null} when the catalogue has not stated them.
   */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "item_port_tags", columnDefinition = "text[]")
  @Nullable
  private List<String> itemPortTags;

  /**
   * The tags the vehicle requires of the items on its own loadout ports, from the P4K catalogue
   * (REQ-P4K-102); empty when it declares none, {@code null} when the catalogue has not stated
   * them.
   */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "required_item_tags", columnDefinition = "text[]")
  @Nullable
  private List<String> requiredItemTags;

  /**
   * The container sizes in SCU the vehicle's cargo grids take, ascending, from the P4K catalogue
   * (REQ-P4K-104); empty for a vehicle without a grid that holds containers, {@code null} when the
   * catalogue has not stated them.
   */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "cargo_container_scu", columnDefinition = "double precision[]")
  @Nullable
  private List<Double> cargoContainerScu;

  /**
   * The ship's power pools, from the P4K catalogue (REQ-P4K-119), or {@code null} when the
   * catalogue has not stated them.
   */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "power_pools", columnDefinition = "jsonb")
  @Nullable
  private ShipPowerPools powerPools;

  /** Whether an insurance claim restores the ship with its loadout, from the P4K catalogue. */
  @Column(name = "insurance_restore_on_claim")
  @Nullable
  private Boolean insuranceRestoreOnClaim;

  /** The entity class name the insurance parameters name, from the P4K catalogue. */
  @Column(name = "insurance_ship_class_name")
  @Nullable
  private String insuranceShipClassName;

  /** The insurance claim time in minutes, from the P4K catalogue. */
  @Column(name = "insurance_claim_minutes")
  @Nullable
  private Double insuranceClaimMinutes;

  /** The shortest insurance claim time in minutes, from the P4K catalogue. */
  @Column(name = "insurance_mandatory_claim_minutes")
  @Nullable
  private Double insuranceMandatoryClaimMinutes;

  /** The insurance expedite fee in aUEC, from the P4K catalogue. */
  @Column(name = "insurance_expedite_fee")
  @Nullable
  private Long insuranceExpediteFee;

  /** Add-on module to a parent ship (not a stand-alone vehicle). */
  @Column(name = "is_addon")
  @Nullable
  private Boolean isAddon;

  /** Boarding-craft profile. */
  @Column(name = "is_boarding")
  @Nullable
  private Boolean isBoarding;

  /** Bomber profile. */
  @Column(name = "is_bomber")
  @Nullable
  private Boolean isBomber;

  /** Cargo-hauler profile. */
  @Column(name = "is_cargo")
  @Nullable
  private Boolean isCargo;

  /** Carrier (can house sub-vessels). */
  @Column(name = "is_carrier")
  @Nullable
  private Boolean isCarrier;

  /** Civilian (non-military) profile. */
  @Column(name = "is_civilian")
  @Nullable
  private Boolean isCivilian;

  /** Concept ship — sold but not flyable. */
  @Column(name = "is_concept")
  @Nullable
  private Boolean isConcept;

  /** Construction / industrial-bay-capable profile. */
  @Column(name = "is_construction")
  @Nullable
  private Boolean isConstruction;

  /** Data-running / hacking profile. */
  @Column(name = "is_datarunner")
  @Nullable
  private Boolean isDatarunner;

  /** Can dock with larger vessels. */
  @Column(name = "is_docking")
  @Nullable
  private Boolean isDocking;

  /** Carries an EMP module. */
  @Column(name = "is_emp")
  @Nullable
  private Boolean isEmp;

  /** Exploration profile. */
  @Column(name = "is_exploration")
  @Nullable
  private Boolean isExploration;

  /** Ground vehicle (rover, tank, bike). */
  @Column(name = "is_ground_vehicle")
  @Nullable
  private Boolean isGroundVehicle;

  /** Ships that act as hangars (can store other ships). */
  @Column(name = "is_hangar")
  @Nullable
  private Boolean isHangar;

  /** Industrial profile (refinery / mining / construction lean). */
  @Column(name = "is_industrial")
  @Nullable
  private Boolean isIndustrial;

  /** Quantum interdiction capability. */
  @Column(name = "is_interdiction")
  @Nullable
  private Boolean isInterdiction;

  /** Has a loading dock (for cargo handling). */
  @Column(name = "is_loading_dock")
  @Nullable
  private Boolean isLoadingDock;

  /** Medical / triage profile. */
  @Column(name = "is_medical")
  @Nullable
  private Boolean isMedical;

  /** Military profile (UEE / faction-issued). */
  @Column(name = "is_military")
  @Nullable
  private Boolean isMilitary;

  /** Mining capability. */
  @Column(name = "is_mining")
  @Nullable
  private Boolean isMining;

  /** Passenger / transport profile. */
  @Column(name = "is_passenger")
  @Nullable
  private Boolean isPassenger;

  /** Quantum enforcement device equipped. */
  @Column(name = "is_qed")
  @Nullable
  private Boolean isQed;

  /** Quantum-travel capable (most ships). */
  @Column(name = "is_quantum_capable")
  @Nullable
  private Boolean isQuantumCapable;

  /** Racing profile. */
  @Column(name = "is_racing")
  @Nullable
  private Boolean isRacing;

  /** Refinery-capable ship. */
  @Column(name = "is_refinery")
  @Nullable
  private Boolean isRefinery;

  /** Refuelling ship. */
  @Column(name = "is_refuel")
  @Nullable
  private Boolean isRefuel;

  /** Field-repair ship. */
  @Column(name = "is_repair")
  @Nullable
  private Boolean isRepair;

  /** Research / science profile. */
  @Column(name = "is_research")
  @Nullable
  private Boolean isResearch;

  /** Salvage-capable ship. */
  @Column(name = "is_salvage")
  @Nullable
  private Boolean isSalvage;

  /** Carries dedicated scanning gear. */
  @Column(name = "is_scanning")
  @Nullable
  private Boolean isScanning;

  /** Science profile (overlaps research; UEX maintains both flags). */
  @Column(name = "is_science")
  @Nullable
  private Boolean isScience;

  /** Tournament-prize / Showdown winner marker. */
  @Column(name = "is_showdown_winner")
  @Nullable
  private Boolean isShowdownWinner;

  /** Atmosphere-capable spaceship (false for ground vehicles). */
  @Column(name = "is_spaceship")
  @Nullable
  private Boolean isSpaceship;

  /** Starter-package eligible. */
  @Column(name = "is_starter")
  @Nullable
  private Boolean isStarter;

  /** Stealth-profile ship. */
  @Column(name = "is_stealth")
  @Nullable
  private Boolean isStealth;

  /** Tractor-beam-equipped. */
  @Column(name = "is_tractor_beam")
  @Nullable
  private Boolean isTractorBeam;

  /** RSI pledge store URL. */
  @Column(name = "url_store", length = 512)
  private String urlStore;

  /** Marketing brochure URL. */
  @Column(name = "url_brochure", length = 512)
  private String urlBrochure;

  /** Ship-specific hotsite URL. */
  @Column(name = "url_hotsite", length = 512)
  private String urlHotsite;

  /** Promotional photo URL. */
  @Column(name = "url_photo", length = 512)
  private String urlPhoto;

  /** Promotional video URL. */
  @Column(name = "url_video", length = 512)
  private String urlVideo;

  /** RSI / community wiki URL. */
  @Column(name = "url_wiki", length = 512)
  private String urlWiki;

  /** English description, filled by the SC Wiki vehicle sync and the P4K import, never by UEX. */
  @Column(name = "description_en", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String descriptionEn;

  /** German description (filled by R4 Wiki sync; UEX does not expose a DE field today). */
  @Column(name = "description_de", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String descriptionDe;

  /** Last successful UEX sync touch. */
  @Column(name = "uex_synced_at")
  private Instant uexSyncedAt;

  /** Last successful SC Wiki sync touch (R4+). */
  @Column(name = "scwiki_synced_at")
  private Instant scwikiSyncedAt;

  /** UEX soft-delete marker. */
  @Column(name = "uex_deleted_at")
  @Nullable
  private Instant uexDeletedAt;

  /** SC Wiki soft-delete marker. */
  @Column(name = "scwiki_deleted_at")
  @Nullable
  private Instant scwikiDeletedAt;

  /** Which external catalogues have written; defaults to UEX_ONLY for R2 inserts. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source_systems", nullable = false, length = 16)
  private GameItemSourceSystem sourceSystems = GameItemSourceSystem.UEX_ONLY;

  /**
   * The P4K GUID, the row's identity in the catalogue and unique per kind (REQ-P4K-007); the SC
   * Wiki UUID stays in {@code external_uuid}.
   */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", unique = true)
  private UUID p4kUuid;

  /**
   * The {@code global.ini} name key without the leading {@code @}, from the P4K import; resolves an
   * exchange {@code locKey} (REQ-XCH-012).
   */
  @Column(name = "name_key", length = 200)
  @Nullable
  private String nameKey;

  /** The origins of the values the P4K import attested in this row's columns (REQ-P4K-085). */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "p4k_value_origins", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private P4kValueOrigins p4kValueOrigins = P4kValueOrigins.NONE;

  /** Last successful KRT P4K Reader import touch; non-null marks P4K participation. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_synced_at")
  private Instant p4kSyncedAt;

  /**
   * When the P4K sweep found the row gone from a complete catalogue (REQ-P4K-011), or {@code null};
   * a later match clears it.
   */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /**
   * When an admin hid the row through a P4K review case (REQ-P4K-016), or {@code null}; no match
   * clears it.
   */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this row (REQ-P4K-005), or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;

  /**
   * The administrator's concept-ship override (REQ-P4K-081). The mapping never writes it: a new row
   * takes the column default {@link ConceptOverride#AUTOMATIC}, and only {@link
   * ShipTypeRepository#changeConceptOverrideIfVersionMatches} changes it, so no write of the row's
   * other columns can carry a stale override back (ADR-0420).
   */
  @Enumerated(EnumType.STRING)
  @Column(
      name = "concept_override",
      nullable = false,
      length = 16,
      insertable = false,
      updatable = false)
  @Setter(AccessLevel.PACKAGE)
  @NotNull
  private ConceptOverride conceptOverride = ConceptOverride.AUTOMATIC;

  /**
   * Optimistic counter of {@link #conceptOverride}, independent of the row {@code @Version}: only
   * an override change bumps it, and no other write of the row moves or checks it.
   */
  @Column(
      name = "concept_override_version",
      nullable = false,
      insertable = false,
      updatable = false)
  @Setter(AccessLevel.PACKAGE)
  private long conceptOverrideVersion;

  /**
   * Whether a confirmed ship text of a row with loaners of the applied loaner matrix revision maps
   * to the type, the matrix's share of the concept mark (REQ-HANGAR-032). Only {@link
   * ShipTypeRepository#changeLoanerMatrixGrants} writes it, so no other write of the row carries a
   * stale value back.
   */
  @Column(name = "loaner_matrix_grants", nullable = false, insertable = false, updatable = false)
  @Setter(AccessLevel.PACKAGE)
  private boolean loanerMatrixGrants;

  /**
   * Whether the applied pledge dataset of p4kx lists the type, the dataset's share of the concept
   * mark (REQ-P4K-087). Only {@link ShipTypeRepository#changeRsiPledge} writes it, so no other
   * write of the row carries a stale value back.
   */
  @Column(name = "rsi_pledge_listed", nullable = false, insertable = false, updatable = false)
  @Setter(AccessLevel.PACKAGE)
  private boolean rsiPledgeListed;

  /**
   * RSI's production stage of a type the pledge dataset lists, or {@code null} when it lists none
   * or a stage the import does not know (REQ-P4K-087). Only {@link
   * ShipTypeRepository#changeRsiPledge} writes it.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "rsi_production_status", length = 16, insertable = false, updatable = false)
  @Setter(AccessLevel.PACKAGE)
  @Nullable
  private RsiProductionStatus rsiProductionStatus;

  /** Whether the P4K import created the type from the pledge dataset (REQ-P4K-087). */
  @Column(name = "rsi_pledge_created", nullable = false)
  private boolean rsiPledgeCreated;

  /**
   * Whether the P4K ship seeding created the type from its record (REQ-P4K-052), as opposed to the
   * pledge dataset (REQ-P4K-087); only a seeded type is held or retired by the seeding rules.
   *
   * @return {@code true} for a type the P4K import created from a ship record
   */
  public boolean isP4kSeeded() {
    return sourceSystems == GameItemSourceSystem.P4K && !rsiPledgeCreated;
  }

  /**
   * Tells whether {@link #scu} is only the installed total: the P4K catalogue left the freight
   * open, and the two amounts are equal.
   *
   * @return {@code true} when the value says nothing about the normal cargo capacity
   */
  public boolean isScuInstalledTotal() {
    return Boolean.FALSE.equals(freightComplete)
        && scu != null
        && installedScu != null
        && scu.compareTo(installedScu) == 0;
  }

  /**
   * Returns the normal cargo capacity (REQ-P4K-031).
   *
   * @return the capacity in SCU, or {@code null} when it is unknown, also when only the installed
   *     total is known
   */
  @Nullable
  public BigDecimal cargoCapacityScu() {
    return isScuInstalledTotal() ? null : scu;
  }

  /**
   * Returns the cargo capacity a trade route plans with (REQ-TRADE-018): the confirmed freight
   * capacity, else the normal cargo capacity, which is an ore capacity on a type UEX marks as
   * mining and not as cargo.
   *
   * @return the capacity in SCU, or {@code null} when it is unknown or an ore capacity
   */
  @Nullable
  public BigDecimal tradeCapacityScu() {
    if (Boolean.TRUE.equals(freightComplete) && freightScu != null) {
      return freightScu;
    }
    return Boolean.TRUE.equals(isMining) && !Boolean.TRUE.equals(isCargo)
        ? null
        : cargoCapacityScu();
  }

  /**
   * Lowers the minimum crew to the maximum when it lies above it, as it can where UEX supplies the
   * minimum and the P4K leads the maximum (REQ-P4K-031).
   */
  public void capCrewMinAtCrewMax() {
    if (crewMin != null && crewMax != null && crewMin > crewMax) {
      crewMin = crewMax;
    }
  }
}
