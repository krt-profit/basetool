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

/** The ship list of the request: one tile per entry with its drive, loadout, reserve and money. */

import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { decimal } from '/js/traderoute/route-format.js';
import { label } from '/js/traderoute/route-markers.js';
import { readShip } from '/js/traderoute/route-reads.js';
import { shipCount } from '/js/traderoute/route-request.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteDraft, ShipEntry } from '/js/traderoute/route-request.js' */

/** @typedef {ApiDto<'MeasuringDrivesDto'>} Drives */
/** @typedef {ApiDto<'OwnShipChoice'>} OwnShip */
/** @typedef {ApiDto<'ShipOutfitChoice'>} Outfit */

/** The fields of an entry that hold a number. */
const NUMBERS = /** @type {const} */ (['count', 'reservedScu', 'startingCapital']);

/** What starts the value of a loadout option that names a stored one. */
const STORED = 'STORED:';

/**
 * Whether a hangar ship carries cargo with any loadout the member can choose.
 *
 * @param {OwnShip} ship the ship
 * @returns {boolean} false when none has room
 */
function hasRoom({ outfit, defaultOutfit, loadouts = [], loadoutSummary }) {
    if (loadoutSummary) return loadoutSummary.hasRoom === true;
    return [outfit, defaultOutfit, ...loadouts.map((loadout) => loadout.outfit)].some(
        (choice) => choice && !choice.refusal,
    );
}

/**
 * @param {'drive' | 'loadout'} kind the unavailable options
 * @param {string} id the ship type or hangar ship
 * @returns {KrtHtml} a retry action for that field
 */
function retryHint(kind, id) {
    const target =
        kind === 'drive'
            ? krtHtml`data-route-drives="${id}"`
            : krtHtml`data-route-loadouts="${id}"`;
    return krtHtml`<p class="form-hint form-hint--status" role="status">${routeText(`${kind}.lost`)} <button type="button" class="btn btn-ghost btn-xs" ${target} aria-label="${routeText('retry')}: ${routeText(`ship.${kind}`)}">${routeText('retry')}</button></p>`;
}

/**
 * Deduplicates the option reads of the ships in the draft.
 *
 * @template {object} T
 */
class ShipOptions {
    /**
     * @param {(id: string, signal: AbortSignal) => Promise<T>} read reads one option list
     * @param {() => void} redraw refreshes the form
     * @param {() => boolean} deferred whether a route is replacing the draft on opening
     */
    constructor(read, redraw, deferred) {
        this.read = read;
        this.redraw = redraw;
        this.deferred = deferred;
        /** @type {Map<string, T | 'lost' | AbortController>} */
        this.entries = new Map();
    }

    /**
     * @param {string} id the ship or type
     * @returns {T | 'reading' | 'lost'} the current list or its loading state
     */
    get(id) {
        if (this.deferred()) return 'reading';
        const known = this.entries.get(id);
        if (known instanceof AbortController) return 'reading';
        if (known !== undefined) return known;
        const controller = new AbortController();
        this.entries.set(id, controller);
        this.read(id, controller.signal)
            .catch(() => /** @type {const} */ ('lost'))
            .then((result) => {
                if (controller.signal.aborted) return;
                this.entries.set(id, result);
                this.redraw();
            });
        return 'reading';
    }

    /** @param {string} id the ship or type whose read failed */
    retry(id) {
        if (this.entries.get(id) !== 'lost') return;
        this.entries.delete(id);
        this.redraw();
    }

    /** @param {ShipEntry[]} ships the selected hangar ships */
    retainShips(ships) {
        for (const [id, entry] of this.entries) {
            if (ships.some(({ hangarShipId }) => hangarShipId === id)) continue;
            if (entry instanceof AbortController) entry.abort();
            this.entries.delete(id);
        }
    }
}

/** Renders the ship list and takes its changes into the draft. */
export class RouteShips {
    /**
     * @param {HTMLElement} box the element that holds the list
     * @param {RouteChoices} choices the choices
     * @param {(shipTypeId: string) => Promise<Drives>} readDrives reads the drives that fit a type
     * @param {() => void} onRead hears that a read arrived and the list has to be drawn again
     */
    constructor(box, choices, readDrives, onRead) {
        this.box = box;
        this.choices = choices;
        this.openingRoute = false;
        const deferred = () => this.openingRoute;
        this.drives = new ShipOptions(readDrives, onRead, deferred);
        this.details = new ShipOptions(readShip, onRead, deferred);
    }

    /**
     * Fills the two pickers that add a ship. They are searchable, so they are filled once.
     *
     * @param {HTMLSelectElement} types the picker of the catalogue types
     * @param {HTMLSelectElement} own the picker of the member's own ships
     */
    fillPickers(types, own) {
        const hold = (/** @type {number | undefined} */ scu) => `${decimal(scu ?? 0)} SCU`;
        krtHtml.set(
            types,
            krtHtml`<option value="">${routeText('ships.addType')}</option>${this.choices.types.map(
                ({ id, name, nameDe, scu }) =>
                    krtHtml`<option value="${id}">${localisedName(name, nameDe)} · ${hold(scu)}</option>`,
            )}`,
        );
        krtHtml.set(
            own,
            krtHtml`<option value="">${routeText('ships.addOwn')}</option>${this.choices.own.map(
                (ship) =>
                    krtHtml`<option value="${ship.id}"${hasRoom(ship) ? '' : krtHtml` disabled`}>${this.choices.shipName(
                        { hangarShipId: ship.id },
                    )} · ${
                        ship.outfit?.refusal
                            ? routeText(`refusal.${ship.outfit.refusal}`)
                            : hold(ship.outfit?.scu)
                    }</option>`,
            )}`,
        );
        for (const [field, { length }] of /** @type {const} */ ([
            [types, this.choices.types],
            [own, this.choices.own],
        ])) {
            field.disabled = false;
            krtSearchableSelect(field, {
                maxResults: length || 1,
                noResultsText: routeText('pick.none'),
            });
        }
    }

    /**
     * Draws the list.
     *
     * @param {RouteDraft} draft the draft
     */
    render(draft) {
        this.details.retainShips(draft.ships);
        const count = shipCount(draft);
        const most = this.choices.limits.ships;
        patchHtml(
            this.box,
            krtHtml`${draft.ships.map((entry, index) => this.tile(entry, index, most - count))}<p class="form-hint">${routeText(
                'ships.count',
                count,
                most,
            )}</p>${count > 1 ? krtHtml`<p class="form-hint">${routeText('ships.convoy')}</p>` : ''}`,
        );
    }

    /**
     * @param {string} id the selected hangar ship
     * @returns {OwnShip | undefined} the complete choice, or the summary until its detail arrives
     */
    selected(id) {
        const ship = this.choices.ownById.get(id);
        if (!ship?.loadoutSummary) return ship;
        const detail = this.details.get(id);
        return typeof detail === 'string' ? ship : detail;
    }

    /**
     * Finds what an entry flies with: a hangar ship with its chosen loadout, or a catalogue type.
     * The active loadout counts for a chosen one that is gone.
     *
     * @param {ShipEntry} entry the entry
     * @returns {Outfit | undefined} its hold and its drive, or nothing for a ship that is gone
     */
    flown({ hangarShipId, shipTypeId, loadout }) {
        if (!hangarShipId) return this.choices.typesById.get(shipTypeId ?? '');
        const ship = this.selected(hangarShipId);
        if (loadout?.kind === 'DEFAULT') return ship?.defaultOutfit;
        if (loadout?.kind === 'STORED' && ship?.loadoutSummary) return undefined;
        const chosen =
            loadout?.kind === 'STORED' &&
            ship?.loadouts?.find(({ id }) => id === loadout.loadoutId);
        return (chosen || ship)?.outfit;
    }

    /**
     * Whether a hangar ship no longer has the loadout chosen for it.
     *
     * @param {ShipEntry} entry the entry
     * @returns {boolean} false while the ship itself is unknown
     */
    loadoutGone({ hangarShipId, loadout }) {
        const ship = this.selected(hangarShipId ?? '');
        return (
            ship !== undefined &&
            !ship.loadoutSummary &&
            loadout?.kind === 'STORED' &&
            !ship.loadouts?.some(({ id }) => id === loadout.loadoutId)
        );
    }

    /**
     * Tells what is known about the drive an entry flies with: the chosen one, else the frozen one,
     * else the one of its ship.
     *
     * @param {ShipEntry} entry the entry
     * @returns {Outfit['drive'] | undefined} the knowledge, or nothing for a ship or a loadout that
     *     is gone
     */
    driveKnowledge(entry) {
        const { quantumDriveId, values } = entry;
        if (quantumDriveId) return 'KNOWN';
        if (!values) return this.flown(entry)?.drive;
        if (!values.drive) return 'UNKNOWN';
        return (values.drive.estimates ?? []).length > 0 ? 'ESTIMATED' : 'KNOWN';
    }

    /**
     * Renders one entry.
     *
     * @param {ShipEntry} entry the entry
     * @param {number} index its position
     * @param {number} room how many ships the list still takes
     * @returns {KrtHtml} its tile
     */
    tile(entry, index, room) {
        const flown = this.flown(entry);
        const own = entry.hangarShipId ? this.selected(entry.hangarShipId) : undefined;
        const name = this.choices.shipName(entry, own) ?? routeText('ship.unknown');
        const scu = entry.values?.scu ?? flown?.scu;
        const drive = this.driveKnowledge(entry);
        const marks = [
            (entry.values?.scuEstimated ?? flown?.scuEstimated) && routeText('mark.scuEstimated'),
            drive === 'ESTIMATED' && routeText('mark.driveEstimated'),
            drive === 'UNKNOWN' && routeText('mark.driveUnknown'),
            flown?.refusal && routeText(`refusal.${flown.refusal}`),
            this.loadoutGone(entry) && routeText('mark.loadoutGone'),
        ].filter((mark) => typeof mark === 'string');
        const id = `route-ship-${index}`;
        return krtHtml`<fieldset class="card card--inset route-ship" data-route-ship="${index}">
            <legend class="visually-hidden">${name}</legend>
            <div class="route-ship__head"><strong>${name}</strong><span class="text-muted">${
                scu === undefined ? routeText('ship.scuUnknown') : `${decimal(scu)} SCU`
            } · ${routeText(entry.hangarShipId ? 'ship.own' : 'ship.type')}</span>
            <button type="button" class="btn btn-icon btn-quiet-danger" data-route-ship-remove aria-label="${routeText(
                'ship.remove',
                name,
            )}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-close"/></svg></button></div>
            ${marks.map((mark) => label(mark, 'info'))}
            <div class="route-fields" id="${id}-fields">${
                entry.hangarShipId
                    ? this.loadoutField(entry, id)
                    : krtHtml`<div class="form-group"><label class="form-label" for="${id}-count">${routeText(
                          'ship.count',
                      )}</label><input id="${id}-count" type="text" data-number-input inputmode="numeric" step="1" min="1" max="${
                          room + (entry.count ?? 1)
                      }" value="${entry.count ?? 1}" data-ship-number="count"></div>`
            }${this.driveField(entry, id)}
            <div class="form-group"><label class="form-label" for="${id}-reserve">${routeText(
                'ship.reserve',
            )}</label><input id="${id}-reserve" type="text" data-number-input inputmode="numeric" step="1" min="0" value="${
                entry.reservedScu ?? 0
            }" data-ship-number="reservedScu"></div>
            <div class="form-group"><label class="form-label" for="${id}-capital">${routeText(
                'ship.capital',
            )}</label><input id="${id}-capital" type="text" data-number-input inputmode="numeric" min="0" step="1" value="${
                entry.startingCapital ?? ''
            }" placeholder="${routeText('ship.unlimited')}" data-ship-number="startingCapital"></div></div>
        </fieldset>`;
    }

    /**
     * Renders the choice of the drive.
     *
     * @param {ShipEntry} entry the entry
     * @param {string} id the start of the field's id
     * @returns {KrtHtml} the field; the first option is the ship's own drive
     */
    driveField(entry, id) {
        const typeId =
            entry.shipTypeId ?? this.selected(entry.hangarShipId ?? '')?.shipTypeId ?? null;
        const read = typeId ? this.drives.get(typeId) : 'lost';
        const drives = typeof read === 'string' ? [] : (read.drives ?? []);
        const factory = drives.find((drive) => drive.factory);
        const first =
            factory && !entry.hangarShipId && !entry.values
                ? routeText('drive.factory', localisedName(factory.name, factory.nameDe))
                : routeText('drive.own');
        return krtHtml`<div class="form-group"><label class="form-label" for="${id}-drive">${routeText(
            'ship.drive',
        )}</label><select id="${id}-drive" data-ship-drive${
            read === 'reading' ? krtHtml` aria-busy="true"` : ''
        }><option value="">${first}</option>${drives.map((drive) => {
            const name = localisedName(drive.name, drive.nameDe);
            return krtHtml`<option value="${drive.id}"${
                drive.id === entry.quantumDriveId ? krtHtml` selected` : ''
            }>${drive.size ? `${name} · S${drive.size}` : name}</option>`;
        })}${this.keptOption(entry.quantumDriveId, drives, 'drive.chosen')}</select>${
            read === 'lost' && typeId ? retryHint('drive', typeId) : ''
        }</div>`;
    }

    /**
     * Renders the choice of a hangar ship's loadout.
     *
     * @param {ShipEntry} entry the entry
     * @param {string} id the start of the field's id
     * @returns {KrtHtml} the field; the active loadout stands first
     */
    loadoutField(entry, id) {
        const shipId = entry.hangarShipId ?? '';
        const ship = this.selected(shipId);
        const stored = ship?.loadouts ?? [];
        const state = ship?.loadoutSummary ? this.details.get(shipId) : null;
        const { kind = 'ACTIVE', loadoutId = null } = entry.loadout ?? {};
        return krtHtml`<div class="form-group"><label class="form-label" for="${id}-loadout">${routeText(
            'ship.loadout',
        )}</label><select id="${id}-loadout" data-ship-loadout${
            state === 'reading' ? krtHtml` aria-busy="true"` : ''
        }><option value="">${routeText('loadout.ACTIVE')}</option><option value="DEFAULT"${
            kind === 'DEFAULT' ? krtHtml` selected` : ''
        }>${routeText('loadout.DEFAULT')}</option>${stored.map(
            (loadout) =>
                krtHtml`<option value="${STORED}${loadout.id}"${
                    loadout.id === loadoutId ? krtHtml` selected` : ''
                }>${loadout.name}</option>`,
        )}${this.keptOption(loadoutId, stored, 'loadout.chosen', STORED)}</select>${
            state === 'lost' ? retryHint('loadout', shipId) : ''
        }</div>`;
    }

    /**
     * Keeps a chosen value visible while the list that names it is missing.
     *
     * @param {string | null | undefined} id the chosen id
     * @param {{ id?: string }[]} listed the listed entries
     * @param {string} key the text of the option
     * @param {string} [prefix] what starts the option's value
     * @returns {KrtHtml | null} the option, or null when nothing is chosen or the list names it
     */
    keptOption(id, listed, key, prefix = '') {
        return id && !listed.some((entry) => entry.id === id)
            ? krtHtml`<option value="${prefix}${id}" selected>${routeText(key)}</option>`
            : null;
    }

    /**
     * Adds a ship.
     *
     * @param {RouteDraft} draft the draft, changed in place
     * @param {'type' | 'own'} source where the ship comes from
     * @param {string} id its id
     * @returns {'full' | 'listed' | null} why it stays out: the list is full or already holds the
     *     hangar ship
     */
    add(draft, source, id) {
        if (shipCount(draft) >= this.choices.limits.ships) return 'full';
        if (source === 'own') {
            if (draft.ships.some((ship) => ship.hangarShipId === id)) return 'listed';
            draft.ships.push({ hangarShipId: id, reservedScu: 0 });
            return null;
        }
        const listed = draft.ships.find(
            (ship) => ship.shipTypeId === id && !ship.values && !ship.quantumDriveId,
        );
        if (listed) listed.count = (listed.count ?? 1) + 1;
        else draft.ships.push({ shipTypeId: id, count: 1, reservedScu: 0 });
        return null;
    }

    /**
     * Takes a changed field into the draft.
     *
     * @param {HTMLInputElement | HTMLSelectElement} field the field
     * @param {RouteDraft} draft the draft, changed in place
     * @returns {boolean} whether the field belongs to a ship
     */
    change(field, draft) {
        const at = field.closest('[data-route-ship]')?.getAttribute('data-route-ship');
        if (at === null || at === undefined) return false;
        const entry = draft.ships[Number(at)];
        const number = NUMBERS.find((name) => name === field.dataset.shipNumber);
        if (number) {
            this.takeNumber(entry, number, field.value, draft);
            field.value = String(entry[number] ?? '');
        } else if (field.dataset.shipDrive !== undefined) {
            entry.quantumDriveId = field.value || undefined;
        } else if (field.dataset.shipLoadout !== undefined) {
            const { value } = field;
            entry.loadout = value.startsWith(STORED)
                ? { kind: 'STORED', loadoutId: value.slice(STORED.length) }
                : value === 'DEFAULT'
                  ? { kind: 'DEFAULT' }
                  : undefined;
        }
        return true;
    }

    /**
     * Takes a number of an entry, held inside its bounds.
     *
     * @param {ShipEntry} entry the entry, changed in place
     * @param {typeof NUMBERS[number]} name the number's name
     * @param {string} text what the member typed
     * @param {RouteDraft} draft the draft of the entry
     */
    takeNumber(entry, name, text, draft) {
        const value = text.trim() === '' ? null : Math.max(0, Math.round(Number(text)));
        if (name === 'count') {
            const others = shipCount(draft) - (entry.count ?? 1);
            entry.count = Math.min(Math.max(1, value ?? 1), this.choices.limits.ships - others);
        } else if (name === 'reservedScu') entry.reservedScu = value ?? 0;
        else entry.startingCapital = value ?? undefined;
    }

    /**
     * Whether a ship of the draft has no known drive, which leaves only the maximum profit.
     *
     * @param {RouteDraft} draft the draft
     * @returns {boolean} true with such a ship
     */
    anyDriveUnknown(draft) {
        return draft.ships.some((entry) => this.driveKnowledge(entry) === 'UNKNOWN');
    }
}
