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

/** The start screen of a route that is built stop by stop (REQ-TRADE-069). */

import { CandidatePanel } from '/js/traderoute/route-candidate-panel.js';
import { stateOf } from '/js/traderoute/route-work.js';

/** @import { RouteEditor } from '/js/traderoute/route-editor.js' */
/** @import { JobPorts } from '/js/traderoute/route-job.js' */

/** Shows the start terminal and lets the member choose the second stop. */
export class StartScreen {
    /**
     * @param {HTMLElement} root the section of the page
     * @param {RouteEditor} editor edits the route
     * @param {Pick<JobPorts, 'fetch' | 'later' | 'cancel'> & { storage: () => Storage }} ports what
     *     the ranking works with
     */
    constructor(root, editor, ports) {
        this.root = root;
        this.editor = editor;
        this.shown = /** @type {string | null} */ (null);
        this.panel = new CandidatePanel(this.part('panel'), editor.choices, ports);
        root.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeTake, routeStart } = button?.dataset ?? {};
            if (routeStart === 'redo') editor.act('redo');
            if (routeTake) this.take(routeTake);
        });
    }

    /**
     * Finds a part of the section.
     *
     * @param {string} name its name
     * @returns {HTMLElement} the part, which the page's template provides
     */
    part(name) {
        return /** @type {HTMLElement} */ (this.root.querySelector(`[data-route-start="${name}"]`));
    }

    /** Shows the screen while the route has its start only, and hides it otherwise. */
    render() {
        const { work, choices, pending } = this.editor;
        const { built } = work;
        const id = built?.startTerminalId;
        const hidden = !built || !id || stateOf(work) !== null || work.job !== null;
        const focused = this.root.contains(document.activeElement);
        this.root.hidden = hidden;
        if (hidden) {
            if (focused) document.getElementById('route-card')?.focus();
            this.panel.leave();
            this.shown = null;
            return;
        }
        const name = choices.terminal(id)?.name ?? '';
        for (const part of this.root.querySelectorAll('[data-route-start="name"]')) {
            part.textContent = name;
        }
        /** @type {HTMLButtonElement} */ (this.part('redo')).disabled = !this.editor
            .history()
            .canRedo();
        this.root.toggleAttribute('data-busy', pending !== null);
        const asked = JSON.stringify(built);
        if (this.shown === asked) return;
        this.shown = asked;
        this.panel.show({
            edit: { request: built, stops: [{ terminalId: id, pinned: true }] },
            position: 1,
            request: built,
            taken: new Set([id]),
            appended: true,
            holdable: false,
            stops: 1,
            ships: built.ships.reduce((sum, { count }) => sum + (count ?? 1), 0),
            verb: 'candidate.second',
        });
    }

    /** Puts the focus on the choice of the second stop. */
    focus() {
        this.part('panel').focus();
    }

    /**
     * Makes the first route with a second stop.
     *
     * @param {string} id its terminal
     */
    take(id) {
        this.editor.begin({ id, name: this.editor.choices.terminal(id)?.name ?? '' });
    }
}
