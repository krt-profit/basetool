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

const PHONE_QUERY = '(width <= 768px)';
const REDUCED_MOTION_QUERY = '(prefers-reduced-motion: reduce)';
const CONDENSED_CLASS = 'is-condensed';

/** The root property that holds the border-box height of the pinned head from the Tablet class up. */
const HEAD_HEIGHT_PROPERTY = '--mission-head-height';

/** The root property that holds the border-box height of the tab dock, pinned on the phone class. */
const DOCK_HEIGHT_PROPERTY = '--mission-dock-height';

/** The root property that holds the border-box height of the edit form's sticky action bar. */
const FORM_ACTIONS_HEIGHT_PROPERTY = '--mission-form-actions-height';

/** The container of the tab panes, whose focused controls are kept clear of the pinned areas. */
const PANES_SELECTOR = '.tab-panes';

/**
 * @typedef {object} MissionHeadParts
 * @property {HTMLElement} sticky the head wrapper that carries `--mission-head-top`
 * @property {HTMLElement} dock the tab dock that pins on the phone class
 * @property {HTMLElement} title the page's `h1` with the mission name
 * @property {HTMLElement} status the head's status badge
 * @property {HTMLElement} miniTitle the mini bar's name button
 * @property {HTMLElement} miniStatus the mini bar's status badge
 * @property {HTMLElement} miniCta the mini bar's sign-up button
 */

/**
 * Looks up every element the head behaviour needs.
 *
 * @returns {MissionHeadParts | null} the parts, or null when the page has no mission head
 */
function findParts() {
    const sticky = document.getElementById('mission-head-sticky');
    const dock = document.getElementById('mission-head-dock');
    const title = document.getElementById('mission-title');
    const status = document.getElementById('mission-status-badge');
    const miniTitle = document.getElementById('mission-head-mini-title');
    const miniStatus = document.getElementById('mission-head-mini-status');
    const miniCta = document.getElementById('mission-head-mini-cta');
    if (!sticky || !dock || !title || !status || !miniTitle || !miniStatus || !miniCta) {
        return null;
    }
    return { sticky, dock, title, status, miniTitle, miniStatus, miniCta };
}

/**
 * Publishes the site header's height as the offset the head and the dock pin below.
 *
 * @param {MissionHeadParts} parts the head elements
 */
function syncOffset(parts) {
    const pageHeader = /** @type {HTMLElement | null} */ (document.querySelector('body > header'));
    if (pageHeader) {
        parts.sticky.style.setProperty('--mission-head-top', `${pageHeader.offsetHeight}px`);
    }
}

/**
 * Marks the dock condensed while it is pinned on the phone class, which shows the mini bar.
 *
 * @param {MissionHeadParts} parts the head elements
 * @param {MediaQueryList} phone the phone-class media query
 */
function syncCondensed(parts, phone) {
    const pinnedTop = parseFloat(getComputedStyle(parts.dock).top);
    const stuck =
        phone.matches &&
        Number.isFinite(pinnedTop) &&
        parts.dock.getBoundingClientRect().top <= pinnedTop + 1;
    parts.dock.classList.toggle(CONDENSED_CLASS, stuck);
}

/**
 * Publishes the border-box height of each pinned element on the root element, from which the page's
 * stylesheet composes its scroll padding (REQ-MISSION-038); an element without a box, such as the
 * head on the phone class or the action bar of a closed edit mode, publishes 0.
 *
 * @param {Array<[HTMLElement, string]>} pinned each pinned element with the root property it fills
 */
function publishHeights(pinned) {
    const root = document.documentElement.style;
    pinned.forEach(([element, property]) => {
        root.setProperty(property, `${Math.ceil(element.getBoundingClientRect().height)}px`);
    });
}

/**
 * Scrolls a keyboard-focused control of the tab panes into the band the root's scroll padding
 * leaves free when a pinned area covers it, for engines that ignore the padding on focus
 * (REQ-MISSION-038). Controls inside a dialog are left alone.
 *
 * @param {FocusEvent} event the focus event
 */
function keepFocusClear(event) {
    const target = event.target;
    if (
        !(target instanceof HTMLElement) ||
        !target.closest(PANES_SELECTOR) ||
        target.closest('dialog') ||
        !target.matches(':focus-visible')
    ) {
        return;
    }
    const padding = getComputedStyle(document.documentElement);
    const top = parseFloat(padding.scrollPaddingTop);
    const bottom = window.innerHeight - parseFloat(padding.scrollPaddingBottom);
    const box = target.getBoundingClientRect();
    if (box.top < top || box.bottom > bottom) {
        target.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    }
}

/**
 * Copies the mission name and status from the head into the mini bar.
 *
 * @param {MissionHeadParts} parts the head elements
 */
function syncMini(parts) {
    parts.miniTitle.textContent = parts.title.textContent;
    parts.miniStatus.className = `${parts.status.className} mission-head-mini__status`;
    parts.miniStatus.textContent = parts.status.textContent;
}

/**
 * Pins the mission head below the site header, publishes it and the edit form's action bar for the
 * page's scroll padding and keeps focused controls clear of them (REQ-MISSION-038) and, on the phone
 * class, shows the condensed mini bar (title, status, sign-up) once the tab dock has stuck
 * (REQ-MISSION-033).
 */
function initMissionDetailHead() {
    const found = findParts();
    if (!found) {
        return;
    }
    const parts = found;
    const phone = window.matchMedia(PHONE_QUERY);
    const actions = /** @type {HTMLElement | null} */ (
        document.querySelector('#mission-form .form-actions--sticky')
    );
    /** @type {Array<[HTMLElement, string]>} */
    const pinned = [
        [parts.sticky, HEAD_HEIGHT_PROPERTY],
        [parts.dock, DOCK_HEIGHT_PROPERTY],
    ];
    if (actions) {
        pinned.push([actions, FORM_ACTIONS_HEIGHT_PROPERTY]);
    }
    let framePending = false;

    function scheduleCondensed() {
        if (framePending) {
            return;
        }
        framePending = true;
        window.requestAnimationFrame(() => {
            framePending = false;
            syncCondensed(parts, phone);
        });
    }

    parts.miniTitle.addEventListener('click', () => {
        const still = window.matchMedia(REDUCED_MOTION_QUERY).matches;
        window.scrollTo({ top: 0, behavior: still ? 'auto' : 'smooth' });
    });
    parts.miniCta.addEventListener('click', () => {
        const signUp = document.getElementById('add-participant-btn');
        if (signUp) {
            signUp.click();
        }
    });

    const mirror = new MutationObserver(() => syncMini(parts));
    mirror.observe(parts.title, { childList: true, characterData: true, subtree: true });
    mirror.observe(parts.status, {
        attributes: true,
        attributeFilter: ['class'],
        childList: true,
        characterData: true,
        subtree: true,
    });

    document.addEventListener('focusin', keepFocusClear);
    window.addEventListener('scroll', scheduleCondensed, { passive: true });
    window.addEventListener('resize', () => {
        syncOffset(parts);
        scheduleCondensed();
    });
    phone.addEventListener('change', scheduleCondensed);
    const resized = new ResizeObserver(() => publishHeights(pinned));
    pinned.forEach(([element]) => resized.observe(element, { box: 'border-box' }));

    syncOffset(parts);
    syncMini(parts);
    publishHeights(pinned);
    scheduleCondensed();
}

initMissionDetailHead();
