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
 * Regression tests for the tabs of the mission page: a link to the loadouts opens the overview while
 * the member does not read them, their tab comes and goes in place (REQ-MISSION-039), and the strip
 * shows the tab that opens (REQ-UI-009).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/krt-fetch.js': 'const krtFetch = {};',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/krt-drafts.js': 'function registerDraftAdapter() {}',
    '/js/kernel/krt-draft-flags.js': 'function readDraftFlags() { return {}; }',
    '/js/kernel/krt-tab-strips.js': 'function revealTab(tab) { window.revealed.push(tab); }',
    '/js/kernel/krt-free-band.js': 'function freeBand() { return { top: 0, bottom: 0 }; }',
};

const settle = () => new Promise((resolve) => setImmediate(resolve));

/**
 * Opens the mission page.
 *
 * @param {{ search: string, readable: boolean, remembered?: string }} page the query of the link,
 *     whether the page renders the loadouts for the member, and the tab the browser remembers
 */
function open({ search, readable, remembered }) {
    const listeners = {};
    const element = (key) => {
        const attributes = { 'data-tab': key };
        const classes = new Set();
        const handlers = {};
        return {
            id: `pane-${key}`,
            hidden: false,
            tabIndex: 0,
            classList: { toggle: (name, on) => (on ? classes.add(name) : classes.delete(name)) },
            getAttribute: (name) => attributes[name],
            setAttribute: (name, value) => (attributes[name] = value),
            addEventListener: (type, handler) => (handlers[type] = handler),
            click: () => handlers.click(),
            shown: (name) => classes.has(name),
        };
    };
    const keys = ['ueb', 'crew', 'loadouts', 'fin'];
    const tabs = keys.map(element);
    const panes = keys.map(element);
    const revealed = [];
    const loadouts = tabs[keys.indexOf('loadouts')];
    loadouts.hidden = !readable;
    const bySelector = { '.tab-nav .tab[data-tab]': tabs, '.tab-pane': panes };
    const location = {
        search,
        hash: '',
        href: `https://basetool.example/missions/7${search}`,
    };
    const context = vm.createContext({
        URL,
        URLSearchParams,
        history: { pushState() {} },
        localStorage: { getItem: () => remembered ?? null, setItem() {} },
        document: {
            querySelectorAll: (selector) => bySelector[selector] ?? [],
            querySelector: (selector) => (selector === '.tab-nav' ? element('nav') : null),
            getElementById: (id) => (id === 'tab-loadouts' ? loadouts : null),
            addEventListener: (type, handler) => (listeners[type] ??= []).push(handler),
        },
        addEventListener() {},
        location,
        missionId: '7',
        revealed,
    });
    context.window = context;
    vm.runInContext(flattenModule('mission/mission-detail-tabs.js', STUBS), context);
    const active = (elements, mark) => keys.filter((_, index) => elements[index].shown(mark));
    return {
        loadouts,
        press: (key) => tabs[keys.indexOf(key)].click(),
        revealed: () => revealed.map((tab) => tab.getAttribute('data-tab')),
        shown() {
            const tab = active(tabs, 'active');
            assert.deepEqual(active(panes, 'on'), tab, 'the shown pane is the one of the tab');
            return tab;
        },
        tell: (type, detail) => listeners[type].forEach((handler) => handler({ detail })),
    };
}

const cases = {
    async 'the strip shows the tab a link opens and the one the member opens next'() {
        const page = open({ search: '?tab=fin', readable: true });
        assert.deepEqual(page.revealed(), ['fin']);
        page.press('loadouts');
        await settle();
        assert.deepEqual(page.revealed(), ['fin', 'loadouts']);
    },

    'a link to the loadouts opens them for a member of the circle'() {
        const page = open({ search: '?tab=loadouts', readable: true });
        assert.deepEqual(page.shown(), ['loadouts']);
    },

    'an old link to the loadouts opens the overview for everyone else'() {
        const page = open({ search: '?tab=loadouts', readable: false });
        assert.deepEqual(page.shown(), ['ueb']);
        assert.equal(page.loadouts.hidden, true);
    },

    'a remembered tab of the loadouts opens the overview once they are out of reach'() {
        const page = open({ search: '', readable: false, remembered: 'loadouts' });
        assert.deepEqual(page.shown(), ['ueb']);
    },

    'a member who leaves the circle loses the tab in place and lands on the overview'() {
        const page = open({ search: '?tab=loadouts', readable: true });
        page.tell('krt:loadouts-withheld');
        assert.equal(page.loadouts.hidden, true);
        assert.deepEqual(page.shown(), ['ueb']);
    },

    async 'a member who joins the circle gets the tab in place and keeps the open one'() {
        const page = open({ search: '?tab=crew', readable: false });
        page.tell('krt:mission-loadouts', { readable: true });
        assert.equal(page.loadouts.hidden, false);
        assert.deepEqual(page.shown(), ['crew']);
        page.loadouts.click();
        await settle();
        assert.deepEqual(page.shown(), ['loadouts']);
    },
};

for (const [name, run] of Object.entries(cases)) {
    await run();
    console.log(`ok - ${name}`);
}
