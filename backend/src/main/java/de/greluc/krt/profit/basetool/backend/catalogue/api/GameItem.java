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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Joint UEX and SC Wiki item, keyed by the shared in-game asset {@link #externalUuid}.
 *
 * <p>The UEX sync writes the UEX-side columns, the Wiki sync joins the same row and fills the
 * Wiki-sourced ones, updating {@link #sourceSystems}. {@link #kind} follows the more-specific-wins
 * rule. The P4K leads name, manufacturer, type, sub-type, size, grade, class and mass: where its
 * {@code p4k_*} value is non-null the displayed column holds it and the other sources leave it
 * alone (REQ-P4K-017). An update writes only the changed columns, so a sync that stamps the row
 * leaves its stored JSON and texts in place (REQ-DATA-016).
 */
@Entity
@DynamicUpdate
@Table(name = "game_item")
@Getter
@Setter
@ToString(exclude = {"manufacturer", "uexCategory", "linkedShipType", "p4kManufacturer"})
@NoArgsConstructor
@AllArgsConstructor
public class GameItem extends AbstractEntity<UUID> implements P4kKeyedRow {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /**
   * In-game RSI asset UUID, the unique cross-source join key between UEX and SC Wiki. Nullable when
   * no source provides one; re-syncs then match on {@link #uexItemId}.
   */
  @Column(name = "external_uuid", unique = true)
  private UUID externalUuid;

  /**
   * Canonical display name: {@link #p4kName} when set, else the live Wiki name, else the UEX name
   * (REQ-P4K-017).
   */
  @Column(nullable = false)
  private String name;

  /**
   * The German name, written by the P4K import only (REQ-P4K-023); pages in German show it, and
   * search and matching run on {@link #name}.
   */
  @Column(name = "name_de")
  @Nullable
  private String nameDe;

  /**
   * Joint manufacturer link. Sticky on UEX in case of a UEX/Wiki disagreement, except that UEX's
   * placeholder "Unknown" never replaces a known manufacturer (REQ-DATA-044).
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "manufacturer_id")
  @Nullable
  private Manufacturer manufacturer;

  /** Joint kind discriminator (more-specific wins; see {@link GameItemKind}). */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private GameItemKind kind = GameItemKind.GENERIC;

  /** Which external catalogues have written to this row; defaults to UEX_ONLY for R2 inserts. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source_systems", nullable = false, length = 16)
  private GameItemSourceSystem sourceSystems = GameItemSourceSystem.UEX_ONLY;

  /** Typed Wiki enrichment with explicit source and relationship-loading evidence. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "wiki_metadata", columnDefinition = "jsonb")
  @Nullable
  private ItemCatalogueMetadata wikiMetadata;

  /** Display identity supplied by the Wiki, independent of the canonical item name. */
  @Column(name = "scwiki_name")
  private String scwikiName;

  /** Display identity supplied by UEX, independent of the canonical item name. */
  @Column(name = "uex_name")
  private String uexName;

  /** SC Wiki URL slug (e.g. {@code "venture-helmet-white-2"}). R4. */
  @Column(name = "scwiki_slug")
  private String scwikiSlug;

  /** RSI engine class name (e.g. {@code "rsi_explorer_armor_light_helmet_01_01_10"}). R4. */
  @Column(name = "class_name")
  @Nullable
  private String className;

  /** Wiki classification (e.g. {@code "FPS.Armor.Helmet"}, {@code "Ship.Weapon.Gun"}). R4. */
  @Column(name = "classification")
  private String classification;

  /** Localised label for {@link #classification}. R4. */
  @Column(name = "classification_label")
  private String classificationLabel;

  /** Wiki type field (free-form taxonomy element). R4. */
  @Column(name = "wiki_type", length = 128)
  private String wikiType;

  /** Wiki type display label. R4. */
  @Column(name = "wiki_type_label", length = 128)
  private String wikiTypeLabel;

  /** Wiki sub-type. R4. */
  @Column(name = "wiki_sub_type", length = 128)
  private String wikiSubType;

  /** Wiki sub-type display label. R4. */
  @Column(name = "wiki_sub_type_label", length = 128)
  private String wikiSubTypeLabel;

  /** Component / weapon size tier. R4. */
  @Column(name = "size_class")
  @Nullable
  private Integer sizeClass;

  /** Item grade marker (often a single character or short tier label). R4. */
  @Column(name = "grade", length = 32)
  private String grade;

  /** In-game component class from the SC Wiki, or {@code null} when absent or unknown. */
  @Enumerated(EnumType.STRING)
  @Column(name = "item_class", length = 16)
  @Nullable
  private ShipComponentClass itemClass;

  /** Item rarity tier. R4. */
  @Column(name = "rarity", length = 32)
  private String rarity;

  /** Mass in kg. R4. */
  @Column(name = "mass")
  private Double mass;

  /** Bounding box X (m). R4. */
  @Column(name = "dimension_x")
  @Nullable
  private Double dimensionX;

  /** Bounding box Y (m). R4. */
  @Column(name = "dimension_y")
  @Nullable
  private Double dimensionY;

  /** Bounding box Z (m). R4. */
  @Column(name = "dimension_z")
  @Nullable
  private Double dimensionZ;

  /** English description from Wiki. R4. */
  @Column(name = "description_en", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String descriptionEn;

  /** German description from Wiki. R4. */
  @Column(name = "description_de", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String descriptionDe;

  /** Wiki flag indicating this is the base variant of a family. R4. */
  @Column(name = "is_base_variant")
  private Boolean isBaseVariant;

  /** Wiki flag indicating this item can be crafted via a blueprint. R4. */
  @Column(name = "is_craftable")
  private Boolean isCraftable;

  /** Last successful SC Wiki sync touch. R4. */
  @Column(name = "scwiki_synced_at")
  private Instant scwikiSyncedAt;

  /** SC Wiki soft-delete marker. R4. */
  @Column(name = "scwiki_deleted_at")
  @Nullable
  private Instant scwikiDeletedAt;

  /** Game version in which the Wiki sync last observed this row. R4. */
  @Column(name = "scwiki_game_version_seen", length = 64)
  private String scwikiGameVersionSeen;

  /** UEX integer item id. Unique across the table; the fastest re-resolution key. */
  @Nullable
  @Column(name = "uex_item_id", unique = true)
  private Integer uexItemId;

  /** UEX kebab-case slug (consumed by R3 slug-fallback resolution). */
  @Column(name = "uex_slug")
  private String uexSlug;

  /** Reference to the UEX category this item belongs to. Drives the kind derivation. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "uex_category_id")
  private UexCategory uexCategory;

  /** Raw UEX company id (denormalised — {@link #manufacturer} is canonical). */
  @Column(name = "uex_company_id")
  private Integer uexCompanyId;

  /** Raw UEX vehicle id for vehicle-bound items (paints, components). */
  @Column(name = "uex_vehicle_id")
  private Integer uexVehicleId;

  /**
   * Resolved {@link ShipType} FK for vehicle-bound items (e.g. "100i Auspicious Red Dog Livery"
   * links to the 100i row). Set from {@link #uexVehicleId} via the {@code ShipTypeRepository}
   * lookup in the sync.
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "linked_ship_type_id")
  @Nullable
  private ShipType linkedShipType;

  /** Primary colour of the variant. */
  @Column(name = "uex_color", length = 64)
  private String uexColor;

  /** Secondary colour of the variant. */
  @Column(name = "uex_color2", length = 64)
  private String uexColor2;

  /** Quality tier (0..n). */
  @Column(name = "uex_quality")
  private Integer uexQuality;

  /** RSI pledge store URL. */
  @Column(name = "uex_url_store", length = 512)
  private String uexUrlStore;

  /** Screenshot URL. */
  @Column(name = "uex_screenshot", length = 512)
  private String uexScreenshot;

  /** UEX flag (0/1) for pledge-store exclusivity, normalised to Boolean. */
  @Column(name = "is_exclusive_pledge")
  @Nullable
  private Boolean isExclusivePledge;

  /** UEX flag for subscriber exclusivity. */
  @Column(name = "is_exclusive_subscriber")
  @Nullable
  private Boolean isExclusiveSubscriber;

  /** UEX flag for concierge exclusivity. */
  @Column(name = "is_exclusive_concierge")
  @Nullable
  private Boolean isExclusiveConcierge;

  /** UEX flag indicating the item also appears in the commodity catalogue. */
  @Column(name = "uex_is_commodity")
  @Nullable
  private Boolean uexIsCommodity;

  /** UEX flag indicating the item is a harvestable. */
  @Column(name = "uex_is_harvestable")
  @Nullable
  private Boolean uexIsHarvestable;

  /** Free-form UEX note (rarely populated; surfaced in admin sync report). */
  @Column(name = "uex_notification", columnDefinition = "TEXT")
  private String uexNotification;

  /** Last successful UEX sync touch. */
  @Column(name = "uex_synced_at")
  private Instant uexSyncedAt;

  /** UEX soft-delete marker. */
  @Column(name = "uex_deleted_at")
  @Nullable
  private Instant uexDeletedAt;

  /** Game version in which UEX last observed this row. */
  @Column(name = "uex_game_version_seen", length = 64)
  private String uexGameVersionSeen;

  /**
   * The P4K GUID, the row's identity in the catalogue and unique per kind (REQ-P4K-007); the SC
   * Wiki UUID stays in {@code external_uuid}.
   */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", unique = true)
  @Nullable
  private UUID p4kUuid;

  /**
   * The {@code global.ini} name key without the leading {@code @}, from the P4K import; resolves an
   * exchange {@code locKey} (REQ-XCH-012).
   */
  @Column(name = "name_key", length = 200)
  @Nullable
  private String nameKey;

  /** Last successful KRT P4K Reader import touch; non-null marks P4K participation. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_synced_at")
  @Nullable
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

  /**
   * When an admin hid the item as not obtainable in the game (REQ-P4K-048), or {@code null} while
   * the pickers offer it; no import, sync, sweep or merge writes it.
   */
  @Column(name = "unobtainable_since")
  @Nullable
  private Instant unobtainableSince;

  /** The P4K import run that last matched this row (REQ-P4K-005), or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;

  /** The origins of the values the P4K import attested in this row's columns (REQ-P4K-085). */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "p4k_value_origins", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private P4kValueOrigins p4kValueOrigins = P4kValueOrigins.NONE;

  /**
   * The P4K's English name (REQ-P4K-017), or {@code null}; while non-null it is {@link #name} and
   * UEX does not write the name.
   */
  @Column(name = "p4k_name")
  @Nullable
  private String p4kName;

  /**
   * The manufacturer the P4K's {@code manufacturerGuid} resolves to (REQ-P4K-017), or {@code null};
   * while non-null it is {@link #manufacturer} and UEX does not write the manufacturer.
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "p4k_manufacturer_id")
  @Nullable
  private Manufacturer p4kManufacturer;

  /**
   * The P4K's item {@code type} (REQ-P4K-017), or {@code null}; while non-null it is {@link
   * #wikiType} and the SC Wiki does not write the type.
   */
  @Column(name = "p4k_type", length = 128)
  @Nullable
  private String p4kType;

  /**
   * The P4K's item {@code subType} (REQ-P4K-017), or {@code null}; while non-null it is {@link
   * #wikiSubType} and the SC Wiki does not write the sub-type.
   */
  @Column(name = "p4k_sub_type", length = 128)
  @Nullable
  private String p4kSubType;

  /**
   * The P4K's item {@code size} (REQ-P4K-017), or {@code null}; while non-null it is {@link
   * #sizeClass} and the SC Wiki does not write the size.
   */
  @Column(name = "p4k_size")
  @Nullable
  private Integer p4kSize;

  /**
   * The raw DataForge {@code grade} of the matched item, whatever its type (REQ-P4K-018), or {@code
   * null}; with {@link #p4kType} it gives the P4K's grade letter.
   */
  @Column(name = "p4k_grade_raw")
  @Nullable
  private Integer p4kGradeRaw;

  /**
   * The P4K's component class (REQ-P4K-019), or {@code null} when the catalogue has none or an
   * unknown one; while non-null it is {@link #itemClass} and the SC Wiki does not write the class.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_item_class", length = 16)
  @Nullable
  private ShipComponentClass p4kItemClass;

  /**
   * The P4K's mass in kg (REQ-P4K-017), or {@code null}; while non-null it is {@link #mass} and the
   * SC Wiki does not write the mass.
   */
  @Column(name = "p4k_mass")
  @Nullable
  private Double p4kMass;

  /**
   * Whether an admin hid the item as not obtainable in the game (REQ-P4K-048).
   *
   * @return {@code true} while {@link #unobtainableSince} is set
   */
  public boolean isUnobtainable() {
    return unobtainableSince != null;
  }

  /**
   * Whether every source dropped the item: the P4K never matched it, the SC Wiki lists it not (it
   * never wrote the row or deleted it), UEX lists it under no live id, and the SC Wiki or UEX
   * stamped its deletion (REQ-P4K-057).
   *
   * @return {@code true} for an item no source lists any more and one source dropped
   */
  public boolean isWithoutSource() {
    boolean listedByWiki = scwikiSyncedAt != null && scwikiDeletedAt == null;
    boolean listedByUex = uexItemId != null && uexDeletedAt == null;
    boolean dropped = scwikiDeletedAt != null || uexDeletedAt != null;
    return p4kUuid == null && !listedByWiki && !listedByUex && dropped;
  }

  /**
   * Whether a new reference may take the item: the P4K lists it, no admin hid it as not obtainable,
   * and some source still lists it (REQ-P4K-013, REQ-P4K-048, REQ-P4K-057); {@link
   * SelectableGameItemJpql#SELECTABLE_ITEM} is its query form.
   *
   * @return {@code false} for a retired, an unobtainable or a sourceless item
   */
  public boolean isSelectable() {
    return !isP4kRetired() && !isUnobtainable() && !isWithoutSource();
  }
}
