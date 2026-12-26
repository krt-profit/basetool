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
 * A measurement on the starmap (REQ-MAP-001, REQ-MAP-006, REQ-MAP-007): its chain of points, the
 * values of the sections between them, and when they are asked for. It knows nothing of the page.
 */

/** @import { LoadState } from '/js/starmap/starmap-loader.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */

/** @typedef {ApiDto<'MeasuredSectionDto'>} MeasuredSection */

/**
 * A measuring point.
 *
 * @typedef {object} MeasuringPoint
 * @property {string} id the map object
 * @property {string} name its last known name
 * @property {string} systemId the star system it lies in
 * @property {'unseen' | 'there' | 'missing'} state whether the map has it; `unseen` while its star
 *     system is not loaded
 */

/** @typedef {Pick<MeasuringPoint, 'id' | 'name' | 'systemId'>} StoredPoint */

/**
 * The way between two consecutive points: `known`, `unknown` and `unreachable` as the backend says,
 * `broken` at a missing point, `asked` while its answer is due and `open` when none is coming.
 *
 * @typedef {'known' | 'unknown' | 'unreachable' | 'broken' | 'asked' | 'open'} SectionState
 */

/**
 * What a measurement shows.
 *
 * @typedef {object} MeasurementView
 * @property {(MeasuringPoint & { letter: string })[]} points the points in order
 * @property {{ state: SectionState, section: MeasuredSection | null }[]} sections the ways between
 *     them, one less than the points
 * @property {{ state: SectionState, metres: number | null, seconds: number | null } | null} total the
 *     whole way, or null below two points
 * @property {MeasuringState} state how far the calculation is
 * @property {string | null} reason why the last request was refused, in the words of the backend
 * @property {ApiDto<'MeasuredDriveDto'> | null} drive the drive the times are computed with, or null
 */

/**
 * `rest` with every value there, `asked` while one is due, `limited` while the budget of the member is
 * used up, `failed` when the calculation or the map data could not be had.
 *
 * @typedef {'rest' | 'asked' | 'limited' | 'failed'} MeasuringState
 */

/**
 * The answer to a request.
 *
 * @typedef {object} MeasurementAnswer
 * @property {number} status the HTTP status, 0 without an answer
 * @property {ApiDto<'MeasurementResponse'> | null} measured the values, or null for a refusal
 * @property {string | null} reason why it was refused, or null
 * @property {number} retryAfter after how many seconds the next request may come
 */

/**
 * What a measurement works with.
 *
 * @typedef {object} MeasurementPorts
 * @property {(points: string[]) => Promise<MeasurementAnswer>} ask measures the way over some points
 * @property {(systemIds: string[]) => Promise<boolean>} reread reads the map objects of star systems
 *     again and tells whether it could
 * @property {(systemId: string) => LoadState | 'gone'} stateOf tells whether a star system is loaded
 * @property {(id: string) => MapObject | undefined} find finds a map object
 * @property {() => number} most tells how many points a measurement holds at most
 * @property {(points: StoredPoint[] | null) => void} store remembers the chain, or null for none
 * @property {(run: () => void, seconds: number) => () => void} later runs something after a time
 *     unless the returned function is called before
 * @property {() => void} onChange hears that something else is to be shown
 * @property {() => void} onMeasured hears that every value is there
 */

/** The statuses of a refusal that a missing point can cause, and of a used up budget. */
const STATUS = { refused: 400, limited: 429 };

/** The code of the letter of the first point. */
const FIRST_LETTER = 'A'.charCodeAt(0);

/**
 * Whether an object can be a measuring point. What left the game only stands in the list.
 *
 * @param {MapObject | undefined} object the object
 * @returns {object is MapObject} true for one the map still has
 */
export function isMeasurable(object) {
    return object !== undefined && object.mark !== 'NOT_IN_GAME';
}

/**
 * Names the way between two points.
 *
 * @param {MeasuringPoint} from the first point
 * @param {MeasuringPoint} to the second one
 * @returns {string} the key of its values
 */
function wayKey(from, to) {
    return `${from.id}>${to.id}`;
}

/** Holds a measurement and asks for its values. */
export class Measurement {
    /** @param {MeasurementPorts} ports what it works with */
    constructor(ports) {
        this.ports = ports;
        this.active = false;
        /** @type {MeasuringPoint[]} */
        this.points = [];
        /** @type {Map<string, MeasuredSection>} */
        this.values = new Map();
        /** @type {MeasuringState} */
        this.state = 'rest';
        /** @type {string | null} */
        this.reason = null;
        /** @type {ApiDto<'MeasuredDriveDto'> | null} */
        this.drive = null;
        this.turn = 0;
        /** Stops the wait for the next request. */
        this.unwait = () => {};
    }

    /**
     * Begins a measurement.
     *
     * @param {StoredPoint[]} [points] the points it begins with
     */
    start(points = []) {
        this.active = true;
        this.values = new Map();
        this.points = points.map(({ id, name, systemId }) => ({
            id,
            name,
            systemId,
            state: 'unseen',
        }));
        this.changed();
    }

    /** Ends the measurement and forgets it. */
    end() {
        this.active = false;
        this.points = [];
        this.values = new Map();
        this.changed();
    }

    /**
     * Appends a point.
     *
     * @param {string} id the map object
     * @returns {'added' | 'same' | 'full' | 'unfit'} whether it was appended, or why not: it is the last
     *     point already, the measurement is full, or the map no longer has the object
     */
    add(id) {
        const object = this.ports.find(id);
        if (!isMeasurable(object)) return 'unfit';
        if (this.points.at(-1)?.id === id) return 'same';
        if (this.points.length >= this.ports.most()) return 'full';
        const { name, systemId } = object;
        this.points = [...this.points, { id, name, systemId, state: 'there' }];
        this.changed();
        return 'added';
    }

    /**
     * Takes a point out and joins its neighbours. Two equal neighbours become one point.
     *
     * @param {number} index its place in the chain
     */
    remove(index) {
        this.points = this.points
            .filter((_, at) => at !== index)
            .filter((point, at, rest) => at === 0 || rest[at - 1].id !== point.id);
        this.changed();
    }

    /** Takes the last point back. */
    takeBack() {
        if (this.points.length > 0) this.remove(this.points.length - 1);
    }

    /**
     * Cuts the chain down to the limit, which may be lower than when the chain was stored.
     *
     * @returns {boolean} whether points were left out
     */
    shorten() {
        const most = this.ports.most();
        if (this.points.length <= most) return false;
        this.points = this.points.slice(0, most);
        this.changed();
        return true;
    }

    /** Compares the chain with the loaded map objects, which were just read. */
    compare() {
        const points = this.points.map((point) => this.compared(point));
        const same = points.every(
            ({ state, name }, at) =>
                state === this.points[at].state && name === this.points[at].name,
        );
        if (same) return;
        this.points = points;
        this.changed();
    }

    /**
     * Compares a point with the loaded map objects.
     *
     * @param {MeasuringPoint} point the point
     * @returns {MeasuringPoint} the point as the map has it; a missing one keeps its last name
     */
    compared(point) {
        const object = this.ports.find(point.id);
        if (isMeasurable(object)) {
            return { ...point, name: object.name, systemId: object.systemId, state: 'there' };
        }
        const loaded = ['ready', 'gone'].includes(this.ports.stateOf(point.systemId));
        return loaded ? { ...point, state: 'missing' } : point;
    }

    /** Forgets every value and asks again, because the conditions are others. */
    renew() {
        this.values = new Map();
        this.drive = null;
        this.measure();
    }

    /** Remembers the chain and asks for what it lacks. */
    changed() {
        this.ports.store(
            this.active
                ? this.points.map(({ id, name, systemId }) => ({ id, name, systemId }))
                : null,
        );
        this.measure();
    }

    /**
     * Lists the parts of the chain without a missing point that lack a value.
     *
     * @returns {MeasuringPoint[][]} the parts, each of two points at least
     */
    due() {
        /** @type {MeasuringPoint[][]} */
        const parts = [[]];
        for (const point of this.points) {
            if (point.state === 'missing') parts.push([]);
            else parts[parts.length - 1].push(point);
        }
        return parts.filter((part) =>
            part.some((point, at) => at > 0 && !this.values.has(wayKey(part[at - 1], point))),
        );
    }

    /**
     * Asks for the values the chain lacks, once every point is known to be on the map. A later call
     * takes the place of this one.
     */
    async measure() {
        this.unwait();
        const turn = ++this.turn;
        this.reason = null;
        const due = this.due();
        this.show(due.length > 0 ? 'asked' : 'rest');
        if (this.points.some(({ state }) => state === 'unseen')) return;
        for (const part of due) {
            const answer = await this.ports.ask(part.map(({ id }) => id));
            if (turn !== this.turn) return;
            if (!answer.measured) {
                await this.refused(answer, turn);
                return;
            }
            answer.measured.sections?.forEach((section, at) =>
                this.values.set(wayKey(part[at], part[at + 1]), section),
            );
            this.drive = answer.measured.drive ?? null;
        }
        if (due.length === 0) return;
        this.show('rest');
        this.ports.onMeasured();
    }

    /**
     * Follows a request that brought no values: waits for the budget, looks for a point that is gone,
     * or says that it failed.
     *
     * @param {MeasurementAnswer} answer the answer
     * @param {number} turn the request
     */
    async refused({ status, reason, retryAfter }, turn) {
        if (status === STATUS.limited) {
            this.unwait = this.ports.later(() => this.measure(), retryAfter);
            this.show('limited');
            return;
        }
        if (status === STATUS.refused) {
            await this.ports.reread([...new Set(this.points.map(({ systemId }) => systemId))]);
            if (turn !== this.turn) return;
        }
        this.reason = reason;
        this.show('failed');
    }

    /**
     * Shows how far the calculation is.
     *
     * @param {MeasuringState} state how far it is
     */
    show(state) {
        this.state = state;
        this.ports.onChange();
    }

    /**
     * Tells how far the calculation is. A star system that could not be loaded keeps it from starting.
     *
     * @returns {MeasuringState} how far it is
     */
    standing() {
        const lost = this.points.some(
            ({ state, systemId }) =>
                state === 'unseen' && this.ports.stateOf(systemId) === 'failed',
        );
        return lost ? 'failed' : this.state;
    }

    /**
     * Describes the way between two consecutive points.
     *
     * @param {MeasuringPoint} from the first point
     * @param {MeasuringPoint} to the second one
     * @returns {MeasurementView['sections'][number]} its state and values
     */
    sectionOf(from, to) {
        if (from.state === 'missing' || to.state === 'missing') {
            return { state: 'broken', section: null };
        }
        const section = this.values.get(wayKey(from, to)) ?? null;
        if (section) {
            const state = /** @type {SectionState} */ (section.status?.toLowerCase());
            return { state, section };
        }
        return { state: this.standing() === 'asked' ? 'asked' : 'open', section };
    }

    /**
     * Describes the measurement.
     *
     * @returns {MeasurementView} what it shows
     */
    view() {
        const sections = this.points
            .slice(1)
            .map((point, index) => this.sectionOf(this.points[index], point));
        return {
            points: this.points.map((point, index) => ({
                ...point,
                letter: String.fromCharCode(FIRST_LETTER + index),
            })),
            sections,
            total: sections.length > 0 ? totalOf(sections) : null,
            state: this.standing(),
            reason: this.reason,
            drive: this.drive,
        };
    }
}

/** What the state of a section makes of the total, the strongest first. */
const TOTAL_RANK = /** @type {const} */ (['unreachable', 'broken', 'unknown', 'asked', 'open']);

/**
 * Adds up the sections. One without a value leaves the total without one.
 *
 * @param {MeasurementView['sections']} sections the sections
 * @returns {NonNullable<MeasurementView['total']>} the whole way
 */
function totalOf(sections) {
    const state = TOTAL_RANK.find((rank) => sections.some((section) => section.state === rank));
    const sum = (/** @type {'metres' | 'seconds'} */ value) => {
        const known = sections.flatMap(({ section }) => section?.[value] ?? []);
        return known.length === sections.length ? known.reduce((a, b) => a + b, 0) : null;
    };
    return { state: state ?? 'known', metres: sum('metres'), seconds: sum('seconds') };
}
