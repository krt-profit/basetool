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

/**
 * What a measurement is computed for (REQ-MAP-004, REQ-MAP-005): the ship with its quantum drive, and
 * whether the avoided connections and systems count. It fills the fields of the page and remembers
 * the choice.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { RouteAvoidanceLists } from '/js/kernel/krt-route-avoidances.js' */
/** @import { MeasuringChoice } from '/js/starmap/starmap-choices.js' */

/** @typedef {ApiDto<'MeasuringShipsDto'>} MeasuringShips */
/** @typedef {ApiDto<'MeasuringDrivesDto'>} MeasuringDrives */

/**
 * The fields of the conditions.
 *
 * @typedef {object} ConditionFields
 * @property {HTMLElement} section the part of the page that holds them
 * @property {HTMLSelectElement} ship the ship
 * @property {HTMLElement} driveField the drive with its label
 * @property {HTMLSelectElement} drive the drive
 * @property {HTMLElement} note what the member has to know about ship and drive
 * @property {HTMLInputElement} avoid the switch for the avoided places
 * @property {HTMLElement} avoidHint what the switch does
 */

/**
 * What the conditions work with.
 *
 * @typedef {object} ConditionPorts
 * @property {MeasuringChoice} choice the remembered choice, changed in place
 * @property {() => void} save remembers it
 * @property {() => Promise<MeasuringShips>} readShips reads the ships to choose from
 * @property {(shipTypeId: string) => Promise<MeasuringDrives>} readDrives reads the drives of a type
 * @property {() => RouteAvoidanceLists} readAvoided reads what the member avoids
 * @property {() => void} onChange hears that every value is to be computed anew
 */

/** The two sources of a ship, as the first part of its option's value. */
const SOURCE = { own: 'own:', type: 'type:' };

/** The element ids of the fields that hear a change. */
const FIELD = { ship: 'starmap-measure-ship', drive: 'starmap-measure-drive' };

/** How many ships the field lists at once. */
const SHIPS_LISTED = 500;

/** Holds the conditions of the measurements. */
export class MeasuringConditions {
    /**
     * @param {ConditionFields} fields the fields
     * @param {ConditionPorts} ports what they work with
     */
    constructor(fields, ports) {
        this.fields = fields;
        this.ports = ports;
        /** @type {MeasuringShips | null} */
        this.ships = null;
        /** @type {MeasuringDrives | null} */
        this.drives = null;
        /** The read of the ships that runs or succeeded. */
        this.shipsRead = /** @type {Promise<void> | null} */ (null);
        /** The read of the drives of the chosen ship. */
        this.drivesRead = Promise.resolve();
        /** What could not be read. */
        this.lost = /** @type {'ships' | 'drives' | null} */ (null);
        this.bind();
        this.render();
    }

    /** @returns {boolean} whether a ship is chosen */
    get timed() {
        return this.ports.choice.ship !== null;
    }

    /**
     * Reads the ships once. A read that failed runs again with the next call.
     *
     * @returns {Promise<void>} settles when the fields show them, or why they do not
     */
    load() {
        this.shipsRead ??= this.readShips();
        return this.shipsRead;
    }

    /** Reads the ships, drops a remembered one that is gone and fills the field. */
    async readShips() {
        this.lost = null;
        this.render();
        try {
            this.ships = await this.ports.readShips();
        } catch (_ignored) {
            this.shipsRead = null;
            this.lost = 'ships';
            this.render();
            return;
        }
        if (this.timed && this.typeId() === null) this.choose(null);
        this.fillShips();
        this.drivesRead = this.readDrives();
        this.render();
    }

    /**
     * Finds the type of the chosen ship among the listed ones.
     *
     * @returns {string | null} the ship type, or null for no ship or one that is gone
     */
    typeId() {
        const { ship } = this.ports.choice;
        const { own = [], types = [] } = this.ships ?? {};
        const found = ship?.own
            ? own.find(({ id }) => id === ship.own)?.shipTypeId
            : types.find(({ id }) => id === ship?.type)?.id;
        return found ?? null;
    }

    /** Reads the drives of the chosen ship and drops a remembered one it does not take. */
    async readDrives() {
        const typeId = this.typeId();
        this.drives = null;
        this.lost = null;
        if (typeId === null) return;
        /** @type {MeasuringDrives | null} */
        let read = null;
        try {
            read = await this.ports.readDrives(typeId);
        } catch (_ignored) {
            if (typeId === this.typeId()) this.lost = 'drives';
        }
        if (typeId !== this.typeId()) return;
        this.drives = read;
        const { ship } = this.ports.choice;
        if (read && ship?.drive && !read.drives?.some(({ id }) => id === ship.drive)) {
            this.choose({ ...ship, drive: null });
        }
        this.render();
    }

    /**
     * Remembers a ship.
     *
     * @param {MeasuringChoice['ship']} ship the ship, or null for none
     */
    choose(ship) {
        this.ports.choice.ship = ship;
        this.ports.save();
    }

    /**
     * Describes the conditions for the backend. It waits for the lists a remembered ship or drive is
     * compared with.
     *
     * @returns {Promise<Pick<ApiDto<'MeasurementRequest'>, 'ship' | 'avoided'>>} the conditions
     */
    async request() {
        const { choice, readAvoided } = this.ports;
        if (choice.ship) await this.load();
        if (choice.ship?.drive) await this.drivesRead;
        const { ship } = choice;
        return {
            ...(ship
                ? {
                      ship: {
                          ...(ship.own
                              ? { hangarShipId: ship.own }
                              : { shipTypeId: ship.type ?? undefined }),
                          ...(ship.drive ? { quantumDriveId: ship.drive } : {}),
                      },
                  }
                : {}),
            ...(choice.avoid ? { avoided: readAvoided() } : {}),
        };
    }

    /**
     * Names a drive of the chosen ship.
     *
     * @param {string | null | undefined} id the drive's item
     * @returns {string | null} its name, or null when it is not among the ship's drives
     */
    driveName(id) {
        const drive = this.drives?.drives?.find((listed) => listed.id === id);
        return drive ? localisedName(drive.name, drive.nameDe) : null;
    }

    /** Fills the field of the ships: the member's own first, then every type. */
    fillShips() {
        const { ship } = this.ports.choice;
        const { own = [], types = [] } = this.ships ?? {};
        const chosen = ship?.own ? SOURCE.own + ship.own : SOURCE.type + (ship?.type ?? '');
        const option = (/** @type {string} */ value, /** @type {string} */ label) =>
            krtHtml`<option value="${value}"${value === chosen ? krtHtml` selected` : ''}>${label}</option>`;
        const field = this.fields.ship;
        updateRegion(
            field,
            krtHtml`<option value="">${mapText('measure.ship.choose')}</option>${own.map(
                ({ id, name, typeName, typeNameDe }) => {
                    const type = localisedName(typeName, typeNameDe);
                    return option(
                        `${SOURCE.own}${id}`,
                        mapText('measure.ship.own', name ? `${name}, ${type}` : type),
                    );
                },
            )}${types.map(({ id, name, nameDe }) =>
                option(`${SOURCE.type}${id}`, localisedName(name, nameDe)),
            )}`,
            {
                onShown: () => {
                    field.disabled = false;
                    krtSearchableSelect(field, {
                        maxResults: SHIPS_LISTED,
                        noResultsText: mapText('measure.ship.none'),
                    });
                },
            },
        );
    }

    /** Shows the drives, the notes and what the switch does. */
    render() {
        const { driveField, drive, note, avoid, avoidHint } = this.fields;
        const { choice, readAvoided } = this.ports;
        driveField.hidden = this.drives === null;
        if (this.drives) updateRegion(drive, this.driveOptions(this.drives));
        updateRegion(note, this.noteMarkup(), { nameHeir: () => avoid });
        const { connections, starSystemIds } = readAvoided();
        const count = connections.length + starSystemIds.length;
        avoid.checked = choice.avoid;
        avoidHint.textContent =
            count > 0 ? mapText('measure.avoid.hint', count) : mapText('measure.avoid.none');
    }

    /**
     * Renders the drives to choose from.
     *
     * @param {MeasuringDrives} drives the drives of the chosen ship
     * @returns {KrtHtml} the options; the first is the ship's own drive
     */
    driveOptions({ drives = [] }) {
        const { ship } = this.ports.choice;
        const factory = drives.find((drive) => drive.factory);
        const own =
            factory && !ship?.own
                ? mapText('measure.drive.factory', localisedName(factory.name, factory.nameDe))
                : mapText('measure.drive.own');
        return krtHtml`<option value="">${own}</option>${drives.map(
            ({ id, name, nameDe, size }) => {
                const label = localisedName(name, nameDe);
                return krtHtml`<option value="${id}"${
                    id === ship?.drive ? krtHtml` selected` : ''
                }>${size ? `${label}, ${mapText('measure.drive.size', size)}` : label}</option>`;
            },
        )}`;
    }

    /**
     * Renders what the member has to know about ship and drive.
     *
     * @returns {KrtHtml} a failure with its retry, that the drives are unchecked, or nothing
     */
    noteMarkup() {
        if (this.lost) {
            return krtHtml`<div class="alert alert-danger" role="alert"><p>${mapText(
                `measure.lost.${this.lost}`,
            )}</p><button type="button" class="btn btn-ghost" data-measure-reload>${mapText(
                'retry',
            )}</button></div>`;
        }
        return this.drives?.fitKnown === false
            ? krtHtml`<p class="measure__note">${mapText('measure.drive.unchecked')}</p>`
            : krtHtml``;
    }

    /**
     * Takes the ship of the field.
     *
     * @param {string} value the value of its option, empty for none
     */
    pickShip(value) {
        const own = value.startsWith(SOURCE.own) ? value.slice(SOURCE.own.length) : null;
        const type = value.startsWith(SOURCE.type) ? value.slice(SOURCE.type.length) : null;
        this.choose(own || type ? { own, type, drive: null } : null);
        this.drivesRead = this.readDrives();
        this.render();
        this.ports.onChange();
    }

    /** Takes over the avoided places another tab has changed. */
    avoidedElsewhere() {
        this.render();
        if (this.ports.choice.avoid) this.ports.onChange();
    }

    /** Reads again what could not be read. */
    async reload() {
        if (this.lost === 'drives') await (this.drivesRead = this.readDrives());
        else await this.load();
        this.ports.onChange();
    }

    /** Hears the fields. The field of the ships is replaced once it can be searched. */
    bind() {
        const { section, note } = this.fields;
        const { choice, save, onChange, readAvoided } = this.ports;
        section.addEventListener('change', (event) => {
            const field = /** @type {HTMLInputElement} */ (event.target);
            if (field.id === FIELD.ship) this.pickShip(field.value);
            else if (field.id === FIELD.drive && choice.ship) {
                this.choose({ ...choice.ship, drive: field.value || null });
                onChange();
            } else if (field === this.fields.avoid) {
                choice.avoid = field.checked;
                save();
                this.render();
                const { connections, starSystemIds } = readAvoided();
                if (connections.length + starSystemIds.length > 0) onChange();
            }
        });
        note.addEventListener('click', (event) => {
            if (/** @type {Element} */ (event.target).closest('[data-measure-reload]')) {
                this.reload();
            }
        });
    }
}
