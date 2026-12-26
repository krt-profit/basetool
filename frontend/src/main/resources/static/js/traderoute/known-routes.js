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

/** Knows which routes of a list are new since a dialog opened, and which one is the member's own (REQ-TRADE-111). */

/** @import { SentContent } from '/js/traderoute/route-content.js' */

/**
 * A listed route.
 *
 * @typedef {{ id?: string, name?: string, note?: string | null }} StoredLine
 */

/**
 * A list of stored routes.
 *
 * @template {StoredLine} Line
 * @typedef {object} RouteList
 * @property {() => Promise<Line[]>} read reads the routes of today
 * @property {(line: Line, content: SentContent) => boolean | Promise<boolean>} holds whether a
 *     listed route holds a content
 * @property {() => number | undefined} [version] the version a request names; a list without one
 *     takes a request that builds on an older state
 */

/**
 * What the member sent.
 *
 * @typedef {object} SentRoute
 * @property {string} name its name
 * @property {string | null} note its note
 * @property {SentContent | null} content what it holds, null when the page does not know it
 */

/**
 * What a look at the list shows.
 *
 * @template {StoredLine} Line
 * @typedef {object} RouteNews
 * @property {Line | null} own the route that holds what was sent, only while a request is unanswered
 * @property {boolean} isFresh whether a route is new since the look before
 */

/**
 * The routes of a list as one opening of a dialog knows them.
 *
 * @template {StoredLine} Line
 */
export class KnownRoutes {
    /**
     * @param {RouteList<Line>} list the list
     * @param {Line[] | null} [shown] the routes the member was shown, null when the page read none
     */
    constructor(list, shown = null) {
        this.list = list;
        this.before = shown && new Set(shown.map(({ id }) => id));
        /** The ids of the new routes the member was told of. */
        this.told = new Set();
        /** The names of the routes that are new since the dialog opened. */
        this.added = /** @type {string[]} */ ([]);
        this.isSent = false;
        /** Whether nobody knows what became of a request of this opening. */
        this.isUnanswered = false;
    }

    /** Reads what the list holds before something is sent. A list that cannot be read stays unknown. */
    async begin() {
        const lines = await this.list.read().catch(() => null);
        if (lines && !this.isSent) this.before = new Set(lines.map(({ id }) => id));
    }

    /**
     * Looks at the list. On a list the page did not know, a route like the sent one counts as new and
     * never as the member's own.
     *
     * @param {SentRoute} sent what the member sent
     * @returns {Promise<RouteNews<Line> | null>} what is new, or null when the list cannot be read
     */
    async look(sent) {
        const lines = await this.list.read().catch(() => null);
        if (!lines) return null;
        const { before } = this;
        const like = this.isUnanswered ? await this.find(lines, sent) : null;
        const added = before ? lines.filter(({ id }) => !before.has(id)) : like ? [like] : [];
        const isFresh = added.some(({ id }) => !this.told.has(id));
        for (const { id } of added) this.told.add(id);
        this.added = added.map(({ name = '' }) => name);
        return { own: before ? like : null, isFresh };
    }

    /**
     * Finds a new route that holds what was sent.
     *
     * @param {Line[]} lines the routes of today
     * @param {SentRoute} sent what the member sent
     * @returns {Promise<Line | null>} the route
     */
    async find(lines, { name, note, content }) {
        if (!content) return null;
        for (const line of lines) {
            const isCandidate =
                !this.before?.has(line.id) && line.name === name && (line.note ?? null) === note;
            if (isCandidate && (await this.list.holds(line, content))) return line;
        }
        return null;
    }
}
