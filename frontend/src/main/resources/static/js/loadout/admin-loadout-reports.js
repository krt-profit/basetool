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

/** The admin page „Loadout-Meldungen" (REQ-LOADOUT-043): its tabs, closing reports and bans. */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { askLast } from '/js/kernel/last-wish.js';
import { isCovered, openOwnDialog } from '/js/kernel/own-dialog.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { createModerator, initModeration } from '/js/loadout/loadout-moderation.js';

const REPORTS_MODAL = 'value-reports-modal';
const PANEL = { container: '#loadout-reports', fragmentValue: 'panel' };

const container = document.getElementById('loadout-reports');

/**
 * Reads a text the page carries for its script.
 *
 * @param {string} name the data attribute's name
 * @returns {string} the text, empty without one
 */
function pageText(name) {
    return container?.dataset[name] || '';
}

const sections = krtPageSections.create({
    topicClass: 'LOADOUT_ADMIN',
    sections: {
        reports: { container: PANEL.container, fragmentValue: PANEL.fragmentValue },
        bans: { container: PANEL.container, fragmentValue: PANEL.fragmentValue },
    },
    pageUrl: () => location.pathname + location.search,
    topic: container?.dataset.liveSyncTopic || null,
    dict: () => ({ refreshError: pageText('loadError') }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 1500 },
});

const send = createModerator({
    refresh: () => sections.refresh('reports', { broadcast: false }),
    text: pageText,
});
initModeration(send, pageText);

krtEvents.on('click', 'loadout-reports-close', (button) => {
    const row = button.closest('[data-open-reports]');
    if (!(row instanceof HTMLElement)) return;
    send('POST', `/shares/${encodeURIComponent(row.dataset.loadoutId || '')}/close`, 'closed', {
        outcome: button.dataset.outcome,
        openReports: Number(row.dataset.openReports),
    });
});

krtEvents.on('click', 'value-reports-close', (button) => {
    const row = button.closest('[data-open-reports]');
    if (!(row instanceof HTMLElement)) return;
    send('POST', '/values/close', 'closed', {
        reported: {
            shipTypeId: row.dataset.shipTypeId,
            value: row.dataset.value,
            buildVersion: row.dataset.buildVersion,
            formulaVersion: Number(row.dataset.formulaVersion),
        },
        outcome: button.dataset.outcome,
        openReports: Number(row.dataset.openReports),
    });
});

krtEvents.on('click', 'value-reports-open', async (button) => {
    const url = button.dataset.url || '';
    const isLast = await askLast({ what: REPORTS_MODAL, of: url }, () =>
        krtFetch.swap({
            url,
            container: '#value-reports',
            history: false,
            errorMessage: pageText('loadError'),
        }),
    );
    if (isLast && !isCovered()) openOwnDialog(REPORTS_MODAL);
});

container?.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!(event.target instanceof HTMLFormElement)) return;
    const member = String(new FormData(event.target).get('memberId') || '');
    if (!member) return;
    if (
        !(await showKrtConfirm(pageText('banTitle'), pageText('banQuestion'), pageText('banTitle')))
    ) {
        return;
    }
    await send('PUT', `/bans/${encodeURIComponent(member)}`, 'banned');
});

container?.addEventListener('click', (event) => {
    const target = event.target;
    const link =
        target instanceof Element
            ? target.closest('a[data-reports-tab], .pagination a[href]')
            : null;
    if (!(link instanceof HTMLAnchorElement)) return;
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    krtFetch.swap({
        url: link.href,
        container,
        fragmentValue: PANEL.fragmentValue,
        history: true,
        errorMessage: pageText('loadError'),
    });
});
