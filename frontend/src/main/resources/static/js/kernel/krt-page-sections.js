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

import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtLiveSync } from '/js/kernel/krt-live-sync.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';

/**
 * Broadcasts changed section keys to a topic's peers; a no-op without a topic or a live channel.
 *
 * @param {string | null | undefined} topic the topic room
 * @param {string | string[]} keys the changed section keys
 */
function publish(topic, keys) {
    if (topic && typeof krtLiveSync.sendChanged === 'function') {
        krtLiveSync.sendChanged(topic, keys);
    }
}

/**
 * Reads the section keys the server allows for a topic class from the head's
 * `meta[name="krt-live-sync-sections"]`.
 *
 * @param {string | undefined} topicClass the `LiveSyncTopicClass` name
 * @returns {string[] | null} the allowed keys, or null without a topic class or a rendered meta
 */
function allowedKeysOf(topicClass) {
    if (!topicClass) {
        return null;
    }
    const meta = document.querySelector(
        `meta[name="krt-live-sync-sections"][data-topic-class="${topicClass}"]`,
    );
    const content = meta ? meta.getAttribute('content') : null;
    if (content === null) {
        console.warn(`[krtPageSections] no server-rendered section keys for ${topicClass}`);
        return null;
    }
    return content.split(',').filter(Boolean);
}

/**
 * Keeps the wired sections the server allows and reports the others.
 *
 * @param {Record<string, { container: string; fragmentValue?: string }>} wired the page's wiring
 * @param {string[] | null} allowed the server's keys, null to keep every wired key
 * @param {string | undefined} topicClass the topic class, for the report
 * @returns {Record<string, { container: string; fragmentValue?: string }>} the allowed wiring
 */
function allowedWiring(wired, allowed, topicClass) {
    if (!allowed) {
        return wired;
    }
    /** @type {Record<string, { container: string; fragmentValue?: string }>} */
    const kept = {};
    Object.keys(wired).forEach((sectionKey) => {
        if (allowed.indexOf(sectionKey) === -1) {
            console.error(
                `[krtPageSections] section '${sectionKey}' is not allowed for ${topicClass}`,
            );
            return;
        }
        kept[sectionKey] = wired[sectionKey];
    });
    return kept;
}

/**
 * Declares a page's sections once and returns the seam that owns the whole live-update
 * choreography: the write with its 409 handling and version propagation, the in-place re-render,
 * the peer broadcast and the receiver for a peer's change (REQ-FE-001…010, ADR-0289).
 *
 * The dict, topic, pageUrl and broadcast callbacks are re-evaluated on every call. The receiver is
 * built here when `config.receiver` is given and the topic (or an explicit event) is known.
 *
 * @param {KrtPageSectionsConfig} config the page's section declaration
 * @returns {KrtPageSections} the page's section seam
 */
function create(config) {
    const allowedKeys = allowedKeysOf(config.topicClass);
    const sections = allowedWiring(config.sections || {}, allowedKeys, config.topicClass);
    const alsoBroadcast = config.alsoBroadcast || [];

    /** @returns {string | null} the topic room, or null while the page has no entity id */
    function topicOf() {
        const topic = typeof config.topic === 'function' ? config.topic() : config.topic;
        return topic || null;
    }

    /** @param {string[]} keys the changed section keys */
    function broadcast(keys) {
        if (typeof config.broadcast === 'function') {
            config.broadcast(keys);
            return;
        }
        publish(topicOf(), alsoBroadcast.length ? keys.concat(alsoBroadcast) : keys);
    }

    /**
     * @param {string | string[]} sectionKeys one key or a list
     * @returns {string[]} the list
     */
    function asList(sectionKeys) {
        return Array.isArray(sectionKeys) ? sectionKeys : [sectionKeys];
    }

    /**
     * Keeps the receiver's view of one container current as soon as its swap settles.
     *
     * @param {KrtPageSection} section the section to re-render
     * @param {string} url the page URL
     * @param {string[]} keys the keys sharing this swap
     * @param {boolean} history whether the page is navigating to the requested URL
     * @param {KrtSectionGuard} [canApply] the guard on a receiver's read
     * @returns {Promise<boolean>} whether the fragment was shown
     */
    async function swapSection(section, url, keys, history, canApply) {
        const finish = receiver?.beginRefresh(
            section.container,
            canApply && (() => keys.forEach(canApply)),
        );
        let shown = false;
        try {
            const dict = /** @type {KrtI18nDict} */ ((config.dict && config.dict()) || {});
            shown = await krtFetch.swap(
                {
                    url,
                    container: section.container,
                    fragmentValue: section.fragmentValue,
                    history,
                    preserveScroll: true,
                    errorMessage: dict[(config.keys || {}).refreshErrorKey] || '',
                },
                canApply && (() => keys.every(canApply)),
            );
            return shown;
        } finally {
            finish?.(shown ? keys : []);
        }
    }

    /**
     * Re-renders one or more sections in place and broadcasts the change once. Sections that share a
     * container and fragment are fetched once. A peer's change that waits behind the pill is dropped
     * for every section this shows anew.
     *
     * @param {string | string[]} sectionKeys the sections to re-render
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` suppresses the peer broadcast
     * @param {KrtSectionGuard} [canApply] the receiver's guard for this peer update
     * @returns {Promise<boolean[]>} one success flag per section
     */
    function refresh(sectionKeys, opts, canApply) {
        const list = asList(sectionKeys);
        const navigateTo = opts?.navigateTo;
        if (!navigateTo && opts?.broadcast !== false) {
            broadcast(list);
        }
        /** @type {Map<string, {keys: string[], swap: Promise<boolean>}>} */
        const swapped = new Map();
        return Promise.all(
            list.map((sectionKey) => {
                const cfg = sections[sectionKey];
                const url = navigateTo || (cfg && config.pageUrl ? config.pageUrl() : null);
                if (
                    !cfg ||
                    !url ||
                    !document.querySelector(cfg.container) ||
                    canApply?.(sectionKey) === false
                ) {
                    return Promise.resolve(false);
                }
                const swapKey = `${cfg.container}|${cfg.fragmentValue || ''}`;
                const pending = swapped.get(swapKey);
                if (pending) {
                    pending.keys.push(sectionKey);
                    return pending.swap;
                }
                const keys = [sectionKey];
                const swap = swapSection(cfg, url, keys, !!navigateTo, canApply);
                swapped.set(swapKey, { keys, swap });
                return swap;
            }),
        );
    }

    /**
     * Broadcasts without re-rendering, for handlers that already patched the DOM.
     *
     * @param {string | string[]} sectionKeys the changed sections
     */
    function notify(sectionKeys) {
        broadcast(asList(sectionKeys));
    }

    /**
     * Decorates write options with the localized strings derived from the section key, the 409
     * routing and the post-write re-render.
     *
     * @template {KrtWriteOpts | KrtSubmitFormOpts} T
     * @param {T} opts the write options; `onConflict` runs instead of `onError` on a conflict, a
     *     409 other than `PESSIMISTIC_LOCK`, is awaited and replaces the conflict confirm unless it
     *     returns false; `propagateVersion` writes the
     *     response version to every `[data-version]` of the section, `refresh` re-renders and
     *     broadcasts those sections after a 2xx and before `onSuccess`
     * @returns {T} the options for the transport
     */
    function decorate(opts) {
        /** @type {KrtI18nDict} */
        const dict = (config.dict && config.dict()) || {};

        /**
         * @param {string | undefined} key the dictionary key
         * @returns {string | undefined} the localized string, undefined for an unnamed key
         */
        function t(key) {
            if (!key) return undefined;
            return krtI18nText(dict[key], `${config.dictName || 'dict'}[${key}]`);
        }
        const key = opts.sectionKey || '';
        const k = config.keys || {};
        const own = sections[key];
        const refreshKeys = opts.refresh ? asList(opts.refresh) : null;
        const userSuccess = opts.onSuccess;
        const userError = opts.onError;
        const onConflict = opts.onConflict;
        return /** @type {T} */ (
            Object.assign({}, opts, {
                serialize: opts.serialize || (key ? `section:${key}` : undefined),
                containerSelector:
                    opts.containerSelector ||
                    (opts.propagateVersion && own ? own.container : undefined),
                sectionLabel: k.saveSectionPrefix ? t(k.saveSectionPrefix + key) : undefined,
                conflictSectionLabel: k.conflictSectionPrefix
                    ? t(k.conflictSectionPrefix + key)
                    : undefined,
                successMessage: t(k.successKey) || opts.successMessage,
                errorMessage: t(k.errorKey) || opts.errorMessage,
                conflict: Object.assign(
                    {
                        title: t(k.conflictTitleKey),
                        reloadLabel: t(k.reloadLabelKey),
                        dismissLabel: t(k.dismissLabelKey),
                        reloadQuestion: t(k.reloadQuestionKey),
                        reloadDetailFallback: t(k.reloadDetailKey),
                    },
                    opts.conflict,
                ),
                /**
                 * @param {number} status the HTTP status
                 * @param {any} body the parsed body
                 * @param {Response} response the response
                 * @returns {Promise<unknown>} truthy when the failure was handled
                 */
                async onError(status, body, response) {
                    if (isConflict(status, body)) {
                        return typeof onConflict === 'function'
                            ? (await onConflict(body, response)) !== false
                            : false;
                    }
                    return typeof userError === 'function'
                        ? userError(status, body, response)
                        : false;
                },
                onSuccess: refreshKeys
                    ? async (/** @type {any} */ body) => {
                          await refresh(refreshKeys);
                          if (typeof userSuccess === 'function') {
                              return userSuccess(body);
                          }
                      }
                    : userSuccess,
            })
        );
    }

    /**
     * Writes through {@link KrtFetchApi.write}. A refused write neither re-renders nor broadcasts.
     *
     * @param {KrtWriteOpts} opts the write options, see {@link decorate}
     * @returns {Promise<KrtWriteResult>} the outcome
     */
    function write(opts) {
        return krtFetch.write(decorate(opts));
    }

    /**
     * Submits a form through {@link KrtFetchApi.submitForm} with the same decoration as a write.
     *
     * @param {KrtSubmitFormOpts} opts the submit options, see {@link decorate}
     * @returns {Promise<KrtWriteResult>} the outcome
     */
    function submitForm(opts) {
        return krtFetch.submitForm(decorate(opts));
    }

    /** @type {KrtReceiver | null} */
    let receiver = null;
    const receiverCfg = config.receiver;
    if (
        receiverCfg &&
        (topicOf() ||
            receiverCfg.retargetable ||
            (receiverCfg.events && receiverCfg.events.changed))
    ) {
        receiver = krtLiveSync.createReceiver({
            topic: topicOf() || undefined,
            sections,
            expand: receiverCfg.expand,
            coalesceMs: receiverCfg.coalesceMs,
            events: receiverCfg.events,
            pill: receiverCfg.pill,
            busyTest: receiverCfg.busyTest,
            fallbackFirst: receiverCfg.fallbackFirst,
            /**
             * @param {string[]} keys the sections a peer changed
             * @param {KrtSectionGuard} canApply rechecks a section at the write
             */
            refresh(keys, canApply) {
                /** @param {string[]} sectionKeys the sections to re-render without a broadcast */
                const run = (sectionKeys) => refresh(sectionKeys, { broadcast: false }, canApply);
                if (typeof receiverCfg.refresh === 'function') {
                    receiverCfg.refresh(keys, run, canApply);
                } else {
                    run(keys);
                }
            },
        });
    }

    return { write, submitForm, refresh, notify, receiver, sections, allowedKeys };
}

/** @type {KrtPageSectionsApi} */
export const krtPageSections = { create, publish };
