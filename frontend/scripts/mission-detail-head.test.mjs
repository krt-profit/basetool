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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

/** Tests of the condensed head of a mission on the phone class (REQ-MISSION-033). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

const MARKUP = `<header></header>
<div id="mission-head-sticky"><h1 id="mission-title">Name</h1><span id="mission-status-badge"></span>
<div id="mission-head-dock"><button id="mission-head-mini-title"></button>
<span id="mission-head-mini-status"></span><button id="mission-head-mini-cta"></button></div></div>`;

/**
 * Opens the head on a phone.
 *
 * @param {number} dockTop where the dock lies in the window, in CSS pixels
 * @param {number} headerHeight how high the site header is, below which the dock pins
 */
function openHead(dockTop, headerHeight) {
    const layout = { dockTop, headerHeight };
    const observed = [];
    const frames = [];
    const document = miniDocument(MARKUP);
    const header = document.querySelector('header');
    const dock = document.getElementById('mission-head-dock');
    dock.getBoundingClientRect = () => ({ top: layout.dockTop, height: 40 });
    document.getElementById('mission-head-sticky').getBoundingClientRect = () => ({ height: 90 });
    document.documentElement.style = { setProperty: () => {} };
    const find = document.querySelector.bind(document);
    document.querySelector = (selector) => (selector === 'body > header' ? header : find(selector));
    const media = { matches: true, addEventListener: () => {} };
    vm.runInNewContext(flattenModule('mission/mission-detail-head.js'), {
        document,
        window: {
            addEventListener: () => {},
            matchMedia: () => media,
            requestAnimationFrame: (run) => frames.push(run),
        },
        getComputedStyle: () => ({ top: `${layout.headerHeight}px` }),
        MutationObserver: class {
            observe() {}
        },
        ResizeObserver: class {
            constructor(hear) {
                this.hear = hear;
            }
            observe(element) {
                observed.push({ element, hear: this.hear });
            }
        },
    });
    const draw = () => frames.splice(0).forEach((run) => run());
    draw();
    return {
        isCondensed: () => dock.matches('.is-condensed'),
        resizeHeader: (height) => {
            layout.headerHeight = height;
            for (const { element, hear } of observed) if (element === header) hear();
            draw();
        },
    };
}

test('the head condenses and unfolds with the height of the site header, without a scroll', () => {
    const head = openHead(100, 60);
    assert.equal(head.isCondensed(), false);
    head.resizeHeader(110);
    assert.equal(head.isCondensed(), true);
    head.resizeHeader(60);
    assert.equal(head.isCondensed(), false);
});
