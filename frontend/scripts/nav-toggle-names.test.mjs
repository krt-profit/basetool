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
 * Holds the names of the two toggles of the page head: a press moves `aria-pressed` and leaves the
 * name alone, so a screen reader hears the state once (REQ-UI-028).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const EVENTS = { '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };' };

/** A button that keeps its attributes. */
class Button {
    /**
     * @param {Record<string, string>} dataset the data attributes
     * @param {string} name the accessible name, also the text
     */
    constructor(dataset, name) {
        this.dataset = dataset;
        this.textContent = name;
        this.title = '';
        this.disabled = false;
        this.attributes = { 'aria-label': name };
    }

    setAttribute(name, value) {
        this.attributes[name] = value;
    }

    getAttribute(name) {
        return this.attributes[name] ?? null;
    }

    closest() {
        return null;
    }
}

/**
 * Runs a module against one state element and one button.
 *
 * @param {string} module the module, relative to `static/js`
 * @param {Record<string, string>} stubs the stand-ins of its imports
 * @param {string} selector the selector that finds the button
 * @param {Button} button the button
 * @param {Button} state the state element
 * @returns {(type: string) => void} fires a document event
 */
function run(module, stubs, selector, button, state) {
    const listeners = {};
    const context = vm.createContext({
        document: {
            querySelector: () => state,
            querySelectorAll: (query) => (query === selector ? [button] : []),
            addEventListener: (type, handler) => (listeners[type] ??= []).push(handler),
        },
        HTMLElement: Button,
        HTMLButtonElement: Button,
        HTMLSelectElement: class {},
        state,
    });
    vm.runInContext(flattenModule(module, { ...EVENTS, ...stubs }), context);
    return (type) => listeners[type].forEach((handler) => handler({}));
}

test('the star keeps its name; at the cap its title says why it is off', () => {
    const star = new Button({ entryKey: 'missions.list' }, '„Einsätze“ als Favorit');
    const state = new Button({ loaded: 'true', max: '2', keys: '', full: 'Höchstens 2' }, '');
    const render = run(
        'kernel/nav-favourites.js',
        {
            '/js/kernel/nav-preferences.js': `
                const NAV_RENDERED_EVENT = 'rendered';
                const favouriteKeys = (element) => element.dataset.keys.split(',').filter(Boolean);
                const stateElement = () => state;
                function starChange() {}
                function writePreferences() {}`,
        },
        '[data-favourite-toggle]',
        star,
        state,
    );
    const seen = (keys) => {
        state.dataset.keys = keys;
        render('rendered');
        return [star.getAttribute('aria-pressed'), star.getAttribute('aria-label'), star.title];
    };
    const name = '„Einsätze“ als Favorit';

    assert.deepEqual(seen(''), ['false', name, name]);
    assert.deepEqual(seen('missions.list'), ['true', name, name]);
    assert.deepEqual(seen('a,b'), ['false', name, 'Höchstens 2']);
    assert.equal(star.disabled, true);
});

test('the start-page button keeps its text', () => {
    const button = new Button({ entryKey: 'missions.list', mode: 'member' }, 'Als Startseite');
    const state = new Button({ loaded: 'true', startMember: '' }, '');
    const render = run(
        'kernel/nav-start-page.js',
        {
            '/js/kernel/dataset-version.js': 'function versionOf() {}',
            '/js/kernel/krt-fetch.js': 'const krtFetch = {};',
            '/js/kernel/nav-appearance.js': 'function applyAppearance() {}',
            '/js/kernel/nav-preferences.js': "const NAV_START_PAGE_EVENT = 'start-page';",
            '/js/kernel/toast.js': 'function showFrontendErrorToast() {}',
        },
        '[data-start-page-toggle]',
        button,
        state,
    );

    state.dataset.startMember = 'missions.list';
    render('start-page');
    assert.equal(button.getAttribute('aria-pressed'), 'true');
    assert.equal(button.textContent, 'Als Startseite');

    state.dataset.startMember = '';
    render('start-page');
    assert.equal(button.getAttribute('aria-pressed'), 'false');
    assert.equal(button.textContent, 'Als Startseite');
});
