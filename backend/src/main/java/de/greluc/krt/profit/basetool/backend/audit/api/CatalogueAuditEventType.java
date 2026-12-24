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

package de.greluc.krt.profit.basetool.backend.audit.api;

import org.jetbrains.annotations.NotNull;

/**
 * The audit event types of Katalog, the catalogue admin area ({@link AuditDomain#CATALOGUE},
 * REQ-AUDIT-001); each is stored under its constant name.
 */
public enum CatalogueAuditEventType implements AuditEventType {
  /** An admin uploaded a P4K catalogue and enqueued its PREVIEW (REQ-P4K-046). */
  CATALOGUE_P4K_PREVIEW_ENQUEUED,
  /** A P4K APPLY recorded its run, with the Build and the counts per kind (REQ-P4K-046). */
  CATALOGUE_P4K_APPLIED,
  /** The concept marks and loaners a P4K APPLY left were settled (REQ-HANGAR-036). */
  CATALOGUE_P4K_LOANERS_SETTLED,
  /** A P4K sweep of one kind ran on the admin's mass-guard override (REQ-P4K-012). */
  CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN,
  /**
   * A P4K APPLY re-applied the newest applied run's Build on the admin's override (REQ-P4K-107).
   */
  CATALOGUE_P4K_BUILD_REAPPLIED,
  /** An admin resolved a P4K review case by keeping the row (REQ-P4K-016). */
  CATALOGUE_P4K_REVIEW_KEPT,
  /** An admin resolved a P4K review case by hiding the row (REQ-P4K-016). */
  CATALOGUE_P4K_REVIEW_HIDDEN,
  /** An admin resolved a material's missing resource group by picking one (REQ-P4K-025). */
  CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED,
  /** An admin assigned the material of a resource that joins no single commodity (REQ-P4K-024). */
  CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED,
  /** A curator resolved a correction's review case by lifting the correction (REQ-P4K-095). */
  CATALOGUE_P4K_REVIEW_LIFTED,
  /** A curator, or an APPLY following scmdb, made a correction of one P4K value (REQ-P4K-093). */
  CATALOGUE_CORRECTION_CREATED,
  /** A correction's value, reasons or evidence changed (REQ-P4K-093, REQ-P4K-098). */
  CATALOGUE_CORRECTION_CHANGED,
  /** A correction was lifted; the next APPLY imports the raw value again (REQ-P4K-093). */
  CATALOGUE_CORRECTION_LIFTED,
  /** A read of scmdb's correction set for the LIVE build, with how it ended (REQ-P4K-097). */
  CATALOGUE_SCMDB_READ,
  /** A curator disabled an scmdb address, lifting its scmdb correction (REQ-P4K-099). */
  CATALOGUE_SCMDB_DISABLED,
  /** A curator enabled a disabled scmdb address again (REQ-P4K-099). */
  CATALOGUE_SCMDB_ENABLED,
  /** An admin confirmed a verified P4K catalogue proposal. */
  CATALOGUE_P4K_REVIEW_APPLIED,
  /** An admin queued a ship identity repair for a compatible P4K import. */
  CATALOGUE_P4K_REVIEW_REPAIR_QUEUED,
  /** An admin withdrew a queued ship identity repair. */
  CATALOGUE_P4K_REVIEW_REPAIR_CANCELLED,
  /** An admin linked a UEX location to a starmap object by hand (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_SET,
  /** An admin unlinked a UEX location from the starmap by hand (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_CLEARED,
  /** An admin handed a UEX location's starmap link back to the P4K import (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_RELEASED,
  /** An admin set a starmap object visible or hidden, or back to the rule (REQ-P4K-038). */
  CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN,
  /** An admin set or cleared the surface type of a planet or moon (REQ-P4K-118). */
  CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED,
  /** An admin hid a game item as not obtainable in the game, or offered it again (REQ-P4K-048). */
  CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED,
  /** An admin linked a P4K shop to a UEX terminal by hand (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_SET,
  /** An admin unlinked a P4K shop from its UEX terminal by hand (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_CLEARED,
  /** An admin handed a P4K shop's terminal link back to the P4K import (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_RELEASED,
  /** An admin linked a P4K faction reputation to a UEX faction by hand (REQ-P4K-110). */
  CATALOGUE_FACTION_LINK_SET,
  /** An admin unlinked a P4K faction reputation from its UEX faction by hand (REQ-P4K-110). */
  CATALOGUE_FACTION_LINK_CLEARED,
  /**
   * An admin handed a faction reputation's UEX faction link back to the P4K import (REQ-P4K-110).
   */
  CATALOGUE_FACTION_LINK_RELEASED,
  /** An admin created a storage place on a starmap object (REQ-P4K-036). */
  CATALOGUE_STORAGE_PLACE_CREATED,
  /** An admin dismissed a storage-place proposal on a starmap object for good (REQ-P4K-086). */
  CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED,
  /** An APPLY moved a storage place to its station's new GUID (REQ-P4K-116). */
  CATALOGUE_STORAGE_PLACE_GUID_MOVED,
  /** An admin moved a storage place to another object by relinking its station (REQ-P4K-117). */
  CATALOGUE_STORAGE_PLACE_RELINKED,
  /** An admin deleted sync-report rows older than a chosen age. */
  CATALOGUE_SYNC_REPORTS_DELETED,
  /**
   * A UEX, SC Wiki or RSI loaner article sync run finished, with its outcome and committed counts.
   */
  CATALOGUE_SYNC_RUN_FINISHED,
  /** An admin read the RSI loaner article at once ("read now", REQ-HANGAR-025). */
  CATALOGUE_LOANER_MATRIX_READ_REQUESTED,
  /** An admin confirmed the ship types an open loaner matrix text maps to (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_CONFIRMED,
  /** An admin changed the ship types a confirmed loaner matrix text maps to (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_REMAPPED,
  /** An admin set a loaner matrix text to ignore (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_IGNORED,
  /** An admin mapped an ignored loaner matrix text to ship types (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_UNIGNORED,
  /**
   * A kept loaner matrix revision came into force, automatically, past the threshold or rolled back
   * to by an admin, with its {@code mode} (REQ-HANGAR-031, REQ-HANGAR-039).
   */
  CATALOGUE_LOANER_REVISION_APPLIED,
  /** An admin set a loaner pair to grant or not to grant (REQ-HANGAR-038). */
  CATALOGUE_LOANER_PAIR_OVERRIDE_SET,
  /** An admin set a loaner pair back to automatic (REQ-HANGAR-038). */
  CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED,
  /** An admin created a material. */
  CATALOGUE_MATERIAL_CREATED,
  /** An admin edited a material. */
  CATALOGUE_MATERIAL_UPDATED,
  /**
   * An admin's edit made a material's resource group or refined material a manual override; nothing
   * records it, it names stored rows only, as a P4K correction holds such a value (REQ-P4K-024,
   * REQ-P4K-025).
   */
  CATALOGUE_MATERIAL_P4K_OVERRIDE_SET,
  /**
   * An admin handed a material's manual override back to the P4K import; nothing records it, it
   * names stored rows only (REQ-P4K-024, REQ-P4K-025).
   */
  CATALOGUE_MATERIAL_P4K_OVERRIDE_RELEASED,
  /** An admin deleted a material. */
  CATALOGUE_MATERIAL_DELETED,
  /**
   * A P4K APPLY hid a UEX commodity no game source knows, or lifted that hide (REQ-P4K-075); the
   * details say which.
   */
  CATALOGUE_MATERIAL_SOURCELESS_VISIBILITY_CHANGED,
  /**
   * A P4K APPLY retired a leftover material no member uses: it hid the row, or deleted it once the
   * row handed its identity to its twin (REQ-P4K-076…078); the details say which.
   */
  CATALOGUE_MATERIAL_LEFTOVER_RETIRED,
  /**
   * A material a second UEX listing keeps beside the material holding the P4K GUID was merged into
   * it (REQ-DATA-046).
   */
  CATALOGUE_MATERIAL_MERGED,
  /** An admin created a material category. */
  CATALOGUE_MATERIAL_CATEGORY_CREATED,
  /** An admin renamed a material category. */
  CATALOGUE_MATERIAL_CATEGORY_UPDATED,
  /** An admin deleted a material category. */
  CATALOGUE_MATERIAL_CATEGORY_DELETED,
  /** An admin created a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_CREATED,
  /** An admin edited a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_UPDATED,
  /** An admin deleted a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_DELETED,
  /** An admin hid or showed a manufacturer. */
  CATALOGUE_MANUFACTURER_VISIBILITY_CHANGED,
  /** An admin chose which SC Wiki entry of a manufacturer listed twice in the Wiki is primary. */
  CATALOGUE_MANUFACTURER_WIKI_PRIMARY_CHANGED,
  /**
   * A manufacturer row only UEX created was merged into the row of the same brand that holds a P4K
   * GUID (REQ-DATA-045).
   */
  CATALOGUE_MANUFACTURER_MERGED,
  /** An admin hid or showed a ship type. */
  CATALOGUE_SHIP_TYPE_VISIBILITY_CHANGED,
  /** A ship type created a second time was merged into the ship type of the same game ship. */
  CATALOGUE_SHIP_TYPE_MERGED,
  /**
   * An admin changed a ship type's concept-ship override; the details carry its {@code from} and
   * {@code to} (REQ-P4K-081).
   */
  CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED,
  /**
   * A ship type became a concept ship or stopped being one; the details carry the {@code cause} and
   * the type status {@code from} and {@code to} (REQ-P4K-081).
   */
  CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED,
  /** A UEX-only row without a game UUID was merged into the game row of the same item. */
  CATALOGUE_ITEM_MERGED,
  /** An admin created a location. */
  CATALOGUE_LOCATION_CREATED,
  /** An admin edited a location. */
  CATALOGUE_LOCATION_UPDATED,
  /** An admin deleted a location. */
  CATALOGUE_LOCATION_DELETED,
  /** An admin hid or showed a terminal. */
  CATALOGUE_TERMINAL_VISIBILITY_CHANGED,
  /** An admin pinned a terminal's loading dock. */
  CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDDEN,
  /** An admin released a terminal's loading-dock pin. */
  CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDE_CLEARED,
  /** An admin pinned a terminal's auto-load flag. */
  CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDDEN,
  /** An admin released a terminal's auto-load pin. */
  CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDE_CLEARED,
  /** An admin pinned a city's loading dock. */
  CATALOGUE_CITY_LOADING_DOCK_OVERRIDDEN,
  /** An admin released a city's loading-dock pin. */
  CATALOGUE_CITY_LOADING_DOCK_OVERRIDE_CLEARED,
  /** An admin pinned an outpost's loading dock. */
  CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDDEN,
  /** An admin released an outpost's loading-dock pin. */
  CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDE_CLEARED,
  /** An admin pinned a POI's loading dock. */
  CATALOGUE_POI_LOADING_DOCK_OVERRIDDEN,
  /** An admin released a POI's loading-dock pin. */
  CATALOGUE_POI_LOADING_DOCK_OVERRIDE_CLEARED,
  /** An admin pinned a space station's loading dock. */
  CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDDEN,
  /** An admin released a space station's loading-dock pin. */
  CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDE_CLEARED,
  /** An admin created a star system. */
  CATALOGUE_STAR_SYSTEM_CREATED,
  /** An admin edited a star system. */
  CATALOGUE_STAR_SYSTEM_UPDATED,
  /** An admin deleted a star system. */
  CATALOGUE_STAR_SYSTEM_DELETED,
  /** An admin created a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_CREATED,
  /** An admin edited a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_UPDATED,
  /** An admin deactivated a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_DEACTIVATED,
  /** An admin reactivated a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_ACTIVATED,
  /** An admin reordered the frequency types. */
  CATALOGUE_FREQUENCY_TYPES_REORDERED,
  /** An admin created a job type. */
  CATALOGUE_JOB_TYPE_CREATED,
  /** An admin edited a job type. */
  CATALOGUE_JOB_TYPE_UPDATED,
  /** An admin deactivated a job type. */
  CATALOGUE_JOB_TYPE_DEACTIVATED,
  /** An admin reactivated a job type. */
  CATALOGUE_JOB_TYPE_ACTIVATED,
  /** The Katalog audit log was exported (REQ-AUDIT-003). */
  CATALOGUE_AUDIT_EXPORTED,
  /** The Katalog audit log was purged (REQ-AUDIT-004). */
  CATALOGUE_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#CATALOGUE}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#CATALOGUE}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.CATALOGUE;
  }
}
