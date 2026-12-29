import { krtSessionGate } from '/js/kernel/krt-fetch.js';
import { isSince, oldestMark, oldestPartMark, pageMark } from '/js/kernel/krt-live-sync-marks.js';
import { krtMaintenance } from '/js/kernel/krt-maintenance.js';
import { holdsUnsaved, UNSAVED_CLEARED_EVENT } from '/js/kernel/krt-unsaved-marks.js';

const DEFAULT_COALESCE_MS = 400;

/** @type {WeakMap<Element, Set<() => void>>} receivers with pending changes behind each button */
const pendingRefreshes = new WeakMap();

/** @type {WeakMap<Element, Set<() => void>>} receivers waiting for a container's local swap */
const localReads = new WeakMap();

/** @type {WeakMap<Element, () => void>} latest live swap a local read would displace */
const liveReads = new WeakMap();

/** @typedef {{generation: number, releasedFocus: Element | null}} SectionChange */

/**
 * Tracks the latest swap on a container and carries interrupted live changes over to a local read.
 *
 * @param {Element} container the swap target
 * @param {() => void} [onInterrupted] rechecks a live read's keys when a local read takes over
 * @returns {() => void} releases the current claim
 */
function beginRead(container, onInterrupted) {
    if (onInterrupted) {
        liveReads.set(container, onInterrupted);
        return () => {
            if (liveReads.get(container) === onInterrupted) liveReads.delete(container);
        };
    }
    const waiting = new Set(localReads.get(container));
    localReads.set(container, waiting);
    const interrupted = liveReads.get(container);
    liveReads.delete(container);
    interrupted?.();
    return () => {
        if (localReads.get(container) !== waiting) return;
        localReads.delete(container);
        waiting.forEach((resume) => resume());
    };
}

/**
 * @typedef {KrtLiveSyncHandlers & { since: string | null, missedBeforeJoin: boolean }} RoomListener
 * A listener, its state and whether it joined after a change that overtook the acknowledgement.
 */

/**
 * @typedef {object} TopicEntry
 * @property {string} state `idle`, `pending`, `subscribed` or `denied`
 * @property {boolean} ackedOnce whether the relay acknowledged the subscription before
 * @property {number} deniedAttempts consecutive indeterminate denials
 * @property {number | null} resubscribeTimer the pending re-subscribe timer, if any
 * @property {boolean} fallbackFirst whether the relay authorizes the room with its class's fallback
 *     read first, because the page performs that read itself
 * @property {Set<RoomListener>} listeners every listener of the room
 * @property {string | null} asked the mark the last first-join frame named
 * @property {string | null} quietSince the mark from which on the room was told of nothing the page
 *     did not hear, while it is subscribed
 * @property {Record<string, KrtPresenceEditor[]> | null} presence the editors the relay last
 *     reported, for a listener that joins later
 */

/**
 * @param {KrtSectionContainer | null | undefined} sectionValue a section map value
 * @returns {string | null} the container selector, or null
 */
function containerSelector(sectionValue) {
    if (typeof sectionValue === 'string') {
        return sectionValue;
    }
    return sectionValue && sectionValue.container ? sectionValue.container : null;
}

/** A question holds no edit, so it is none of the dialogs that hold a refresh back. */
const EDIT_DIALOGS = '.krt-modal-overlay:not(.krt-confirm-overlay)';

function anyModalOpen() {
    return Array.prototype.some.call(document.querySelectorAll(EDIT_DIALOGS), (o) => {
        return window.getComputedStyle(o).display !== 'none';
    });
}

const syncSocket = (function () {
    const RECONNECT_BASE_MS = 1000;
    const RECONNECT_MAX_MS = 30000;
    const SOCKET_CAP_CLOSE_CODE = 4029;
    const TERMS_GATE_CLOSE_CODE = 4003;
    const SERVICE_RESTART_CLOSE_CODE = 1012;
    const DENY_REASON_INDETERMINATE = 'indeterminate';
    const RESUBSCRIBE_BASE_MS = 1000;
    const RESUBSCRIBE_MAX_MS = 30000;
    const RESUBSCRIBE_MAX_ATTEMPTS = 5;
    /** @type {Record<string, TopicEntry>} */
    const topics = Object.create(null);
    /** @type {{topic: string, sections: string[]}[]} */
    const publishBuffer = [];
    /** @type {WebSocket | null} */
    let ws = null;
    let reconnectDelay = RECONNECT_BASE_MS;
    /** @type {number | null} */
    let reconnectTimer = null;
    let stopped = false;

    function socketUrl() {
        const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        return `${proto}//${window.location.host}/ws/sync`;
    }

    function isOpen() {
        return ws && ws.readyState === WebSocket.OPEN;
    }

    /**
     * @param {object} obj the message to serialize and send
     * @returns {boolean} whether the socket accepted it
     */
    function rawSend(obj) {
        if (!isOpen() || !ws) {
            return false;
        }
        try {
            ws.send(JSON.stringify(obj));
            return true;
        } catch (_e) {
            return false;
        }
    }

    /**
     * Asks the relay for a room. The frame of a first join says so and names the oldest state the
     * room's listeners show; every later join is followed by a new reading anyway.
     *
     * @param {string} topic the topic room
     * @param {TopicEntry} entry the topic's state
     */
    function sendSubscribe(topic, entry) {
        entry.state = 'pending';
        entry.quietSince = null;
        const first = !entry.ackedOnce;
        entry.asked = first
            ? oldestMark([...entry.listeners].map((listener) => listener.since))
            : null;
        rawSend({
            type: 'subscribe',
            topic,
            ...(entry.fallbackFirst && { fallbackFirst: true }),
            ...(first && { first: true }),
            ...(entry.asked && { since: entry.asked }),
        });
    }

    function ensureSocket() {
        if (stopped) {
            return;
        }
        if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) {
            return;
        }
        try {
            ws = new WebSocket(socketUrl());
        } catch (_e) {
            scheduleReconnect();
            return;
        }
        ws.addEventListener('open', onOpen);
        ws.addEventListener('message', onMessage);
        ws.addEventListener('close', onClose);
        ws.addEventListener('error', () => {});
    }

    function onOpen() {
        reconnectDelay = RECONNECT_BASE_MS;
        Object.keys(topics).forEach((t) => {
            if (topics[t].state !== 'denied' || topics[t].deniedAttempts > 0) {
                topics[t].deniedAttempts = 0;
                sendSubscribe(t, topics[t]);
            }
        });
        while (publishBuffer.length) {
            const p = /** @type {{topic: string, sections: string[]}} */ (publishBuffer.shift());
            rawSend({ type: 'changed', topic: p.topic, sections: p.sections });
        }
    }

    /** @param {TopicEntry} entry the topic whose re-subscribe timer is cancelled */
    function clearResubscribe(entry) {
        if (entry.resubscribeTimer) {
            window.clearTimeout(entry.resubscribeTimer);
            entry.resubscribeTimer = null;
        }
    }

    /**
     * @param {string} topic the denied topic
     * @param {TopicEntry} entry the topic's state
     */
    function scheduleResubscribe(topic, entry) {
        clearResubscribe(entry);
        const ceiling = Math.min(
            RESUBSCRIBE_MAX_MS,
            RESUBSCRIBE_BASE_MS * Math.pow(2, entry.deniedAttempts),
        );
        entry.deniedAttempts += 1;
        const wait = RESUBSCRIBE_BASE_MS + Math.random() * ceiling;
        entry.resubscribeTimer = window.setTimeout(() => {
            entry.resubscribeTimer = null;
            if (topics[topic] !== entry || entry.state !== 'idle' || !isOpen()) {
                return;
            }
            sendSubscribe(topic, entry);
        }, wait);
    }

    /**
     * @param {TopicEntry} entry the room
     * @param {(listener: RoomListener) => void} call what each of its listeners hears
     */
    function tellAll(entry, call) {
        [...entry.listeners].forEach(call);
    }

    /**
     * Notes the mark from which on the room is quiet; the later one of two counts.
     *
     * @param {TopicEntry} entry the room
     * @param {string | null | undefined} mark the mark
     */
    function noteQuiet(entry, mark) {
        if (mark && !isSince(entry.quietSince, mark)) entry.quietSince = mark;
    }

    /**
     * Tells whether a listener shows a state older than a mark.
     *
     * @param {RoomListener} listener the listener
     * @param {string | null} quietSince the mark from which on the room is quiet
     * @returns {boolean} true also when the two cannot be compared
     */
    function showsOlder(listener, quietSince) {
        return listener.since !== quietSince && !isSince(listener.since, quietSince);
    }

    /**
     * Tells a listener that joined an acknowledged room what the others heard already, once its
     * caller holds the subscription.
     *
     * @param {TopicEntry} entry the room
     * @param {RoomListener} listener the listener
     */
    function catchUp(entry, listener) {
        Promise.resolve().then(() => {
            if (!entry.listeners.has(listener) || entry.state !== 'subscribed') return;
            listener.onSubscribed?.();
            if (!isSince(listener.since, entry.quietSince)) listener.onResync?.();
            if (entry.presence) listener.onPresence?.(entry.presence);
        });
    }

    /** @param {MessageEvent} ev the relay message */
    function onMessage(ev) {
        let msg;
        try {
            msg = JSON.parse(ev.data);
        } catch (_e) {
            return;
        }
        const entry = msg && msg.topic ? topics[msg.topic] : null;
        if (!entry) {
            return;
        }
        if (msg.type === 'subscribed') {
            const readAll = entry.ackedOnce || msg.missed !== false;
            noteQuiet(entry, readAll ? msg.mark : entry.asked);
            entry.deniedAttempts = 0;
            clearResubscribe(entry);
            entry.state = 'subscribed';
            entry.ackedOnce = true;
            tellAll(entry, (listener) => {
                listener.onSubscribed?.();
                if (readAll || listener.missedBeforeJoin || showsOlder(listener, entry.asked)) {
                    listener.onResync?.();
                }
            });
        } else if (msg.type === 'denied') {
            const retryable =
                msg.reason === DENY_REASON_INDETERMINATE &&
                entry.deniedAttempts < RESUBSCRIBE_MAX_ATTEMPTS;
            entry.state = retryable ? 'idle' : 'denied';
            if (retryable) {
                scheduleResubscribe(msg.topic, entry);
            }
            tellAll(entry, (listener) => listener.onDenied?.());
        } else if (msg.type === 'changed') {
            const sections = Array.isArray(msg.sections) ? msg.sections : [];
            noteQuiet(entry, msg.mark);
            tellAll(entry, (listener) => listener.onChanged?.(sections));
        } else if (msg.type === 'presence') {
            const editors = msg.sections || {};
            entry.presence = editors;
            tellAll(entry, (listener) => listener.onPresence?.(editors));
        }
    }

    /** @param {CloseEvent} ev the close event */
    function onClose(ev) {
        ws = null;
        if (ev && ev.code === TERMS_GATE_CLOSE_CODE) {
            stopped = true;
            if (reconnectTimer) {
                window.clearTimeout(reconnectTimer);
                reconnectTimer = null;
            }
            krtSessionGate.redirect(ev.reason);
            return;
        }
        if (ev && ev.code === SOCKET_CAP_CLOSE_CODE) {
            reconnectDelay = RECONNECT_MAX_MS;
        }
        if (ev && ev.code === SERVICE_RESTART_CLOSE_CODE) {
            krtMaintenance.enter();
        }
        Object.keys(topics).forEach((t) => {
            clearResubscribe(topics[t]);
            if (topics[t].state !== 'denied') {
                topics[t].state = 'pending';
            }
        });
        if (Object.keys(topics).length || publishBuffer.length) {
            scheduleReconnect();
        }
    }

    function scheduleReconnect() {
        if (reconnectTimer) {
            return;
        }
        const wait = Math.random() * Math.min(RECONNECT_MAX_MS, reconnectDelay);
        reconnectTimer = window.setTimeout(() => {
            reconnectTimer = null;
            reconnectDelay = Math.min(RECONNECT_MAX_MS, reconnectDelay * 2);
            ensureSocket();
        }, wait);
    }

    return {
        /**
         * Joins a room. Several listeners of a page share it; the last one that leaves frees it.
         *
         * @param {string} topic the topic room
         * @param {KrtLiveSyncHandlers} handlers the callbacks to register
         * @param {KrtLiveSyncSubscribeOptions} [options] how the relay authorizes the room and from
         *     when the listener's state is
         * @returns {{unsubscribe(): void}} the subscription handle
         */
        subscribe(topic, handlers, options) {
            if (!topic) {
                return { unsubscribe() {} };
            }
            const entry = (topics[topic] ||= {
                state: 'idle',
                ackedOnce: false,
                deniedAttempts: 0,
                resubscribeTimer: null,
                fallbackFirst: false,
                listeners: new Set(),
                asked: null,
                quietSince: null,
                presence: null,
            });
            const since = options?.since === undefined ? pageMark() : options.since;
            /** @type {RoomListener} */
            const listener = {
                ...handlers,
                since,
                missedBeforeJoin:
                    entry.state === 'pending' &&
                    entry.quietSince !== null &&
                    !isSince(since, entry.quietSince),
            };
            entry.listeners.add(listener);
            entry.fallbackFirst ||= !!(options && options.fallbackFirst);
            ensureSocket();
            if (isOpen() && entry.state === 'subscribed') {
                catchUp(entry, listener);
            } else if (isOpen() && entry.state !== 'pending') {
                sendSubscribe(topic, entry);
            }
            return {
                unsubscribe() {
                    if (!entry.listeners.delete(listener) || entry.listeners.size > 0) return;
                    clearResubscribe(entry);
                    delete topics[topic];
                },
            };
        },
        /**
         * @param {string} topic the topic room
         * @param {string | string[]} sections the changed section keys
         */
        sendChanged(topic, sections) {
            if (!topic || stopped) {
                return;
            }
            const secs = Array.isArray(sections) ? sections : [sections];
            ensureSocket();
            if (!rawSend({ type: 'changed', topic, sections: secs })) {
                publishBuffer.push({ topic, sections: secs });
            }
        },
        /**
         * @param {string} topic the topic room
         * @param {string} type the presence message type
         * @param {string} sectionKey the section the presence refers to
         */
        sendPresence(topic, type, sectionKey) {
            if (!topic || !type) {
                return;
            }
            ensureSocket();
            rawSend({ type, topic, sectionKey });
        },
        subscribedTopics() {
            return Object.keys(topics).filter((t) => {
                return topics[t].state === 'subscribed';
            });
        },
    };
})();

/**
 * Builds a receiver that applies inbound peer changes: coalesces them, defers busy sections behind
 * a pill and calls `cfg.refresh` with the sections ready to re-render.
 *
 * @param {KrtReceiverConfig} cfg the receiver configuration
 * @returns {KrtReceiver} the receiver
 */
function createReceiver(cfg) {
    /** @type {Record<string, KrtSectionContainer>} */
    const sections = (cfg && cfg.sections) || {};
    const refreshFn = cfg && cfg.refresh;
    const coalesceMs = cfg && cfg.coalesceMs ? cfg.coalesceMs : DEFAULT_COALESCE_MS;
    /** @type {NonNullable<KrtReceiverConfig['pill']>} */
    const pillCfg = (cfg && cfg.pill) || {};
    const pillId = pillCfg.id || 'krt-livesync-pill';
    const pillClassName = 'krt-livesync-pill';
    const extraBusyTest = cfg && cfg.busyTest;

    /** @type {Record<string, string | null>} */
    const sectionContainers = {};
    Object.keys(sections).forEach((sectionKey) => {
        sectionContainers[sectionKey] = containerSelector(sections[sectionKey]);
    });
    /** @returns {string[]} the selectors of the sections that have a container */
    function allContainers() {
        return Object.values(sectionContainers).filter((selector) => selector !== null);
    }
    /** Signal sections are never deferred and never part of a refresh of every section. */
    const signalSections = Object.keys(sections).filter((sectionKey) => {
        const value = sections[sectionKey];
        return typeof value === 'object' && value !== null && value.signal === true;
    });
    const allSections = Object.keys(sectionContainers).filter((sectionKey) => {
        return signalSections.indexOf(sectionKey) < 0;
    });

    /** The number of the latest change; a waiting section holds the number of its own latest one. */
    let latestChange = 0;
    /** @type {Record<string, SectionChange>} */
    let pendingNow = {};
    /** @type {Record<string, number>} */
    let deferred = {};
    /** @type {number | null} */
    let timer = null;

    /**
     * Checks modals, focus, unsaved edits and the page's own busy test.
     *
     * @param {string} sectionKey the section to test
     * @param {Element | null} [releasedFocus] the control focused when this change was released
     * @returns {boolean} whether the section must not be re-rendered now
     */
    function sectionBusy(sectionKey, releasedFocus = null) {
        if (signalSections.indexOf(sectionKey) >= 0) {
            return false;
        }
        const section = sections[sectionKey];
        const outsideModal =
            section !== null && typeof section === 'object' && section.refreshWhileModalOpen;
        if (!outsideModal && anyModalOpen()) {
            return true;
        }
        const sel = sectionContainers[sectionKey];
        const active = document.activeElement;
        const containers = sel ? document.querySelectorAll(sel) : [];
        for (const container of containers) {
            if (
                (active && active !== releasedFocus && container.contains(active)) ||
                holdsUnsaved(container)
            ) {
                return true;
            }
        }
        return !!extraBusyTest?.(sectionKey, containers[0] ?? null);
    }

    /**
     * @param {string} key the live swap's actual target section
     * @param {SectionChange} change the announcement that triggered this read
     * @returns {boolean} whether a local read must finish before this change can run
     */
    function waitForLocal(key, change) {
        const selector = sectionContainers[key];
        const container = selector && document.querySelector(selector);
        const waiting = container && localReads.get(container);
        if (!waiting || signalSections.includes(key)) return false;
        waiting.add(scheduleFlush);
        if (!pendingNow[key] || pendingNow[key].generation < change.generation) {
            pendingNow[key] = change;
        }
        return true;
    }

    /** @param {Record<string, SectionChange>} changes ready sections and the latest change to each */
    function refresh(changes) {
        const keys = Object.keys(changes);
        if (!keys.length || !refreshFn) return;
        // A view change can narrow the pending set, but must not add completed dependencies again.
        const current = cfg.expand?.(keys);
        const ready = keys.filter(
            (key) => (!current || current.includes(key)) && !waitForLocal(key, changes[key]),
        );
        if (!ready.length) return;
        const source = subscription;
        const additional = {
            generation: Math.max(...ready.map((key) => changes[key].generation)),
            releasedFocus: null,
        };
        refreshFn(ready, (sectionKey) => {
            if (source !== subscription) return false;
            const change = ready.includes(sectionKey) ? changes[sectionKey] : additional;
            if (waitForLocal(sectionKey, change)) return false;
            if (!sectionBusy(sectionKey, change.releasedFocus)) return true;
            deferred[sectionKey] = Math.max(deferred[sectionKey] ?? 0, change.generation);
            showPill();
            return false;
        });
    }

    function hidePillIfEmpty() {
        if (Object.keys(deferred).length) return;
        const pill = document.getElementById(pillId);
        if (!pill) return;
        const waiting = pendingRefreshes.get(pill);
        if (waiting?.delete(flushReadyDeferred) && !waiting.size) pill.remove();
    }

    /**
     * Re-renders the deferred sections that are no longer busy and drops the pill once none is left.
     *
     * @param {Element | null} [settledForm] the form whose unsaved mark was just cleared
     */
    function flushReadyDeferred(settledForm = null) {
        const active = document.activeElement;
        const releasedFocus = active && settledForm?.contains(active) ? active : null;
        flushChanges(Object.keys(deferred), releasedFocus);
    }

    function showPill() {
        const existing = document.getElementById(pillId);
        if (existing) {
            pendingRefreshes.get(existing)?.add(flushReadyDeferred);
            return;
        }
        const fallbackLabel =
            (window.krtLiveSyncI18n && window.krtLiveSyncI18n.updatesAvailable) || '';
        const label =
            typeof pillCfg.label === 'function' ? pillCfg.label() || fallbackLabel : fallbackLabel;
        const pill = document.createElement('button');
        pill.id = pillId;
        pill.type = 'button';
        pill.className = pillClassName;
        pill.textContent = label;
        const waiting = new Set([flushReadyDeferred]);
        pendingRefreshes.set(pill, waiting);
        pill.addEventListener('click', () => {
            for (const flush of [...waiting]) flush();
        });
        document.body.appendChild(pill);
    }

    function deferAllVisibleSections() {
        latestChange += 1;
        let anyVisible = false;
        (cfg.expand?.(allSections) ?? allSections).forEach((sectionKey) => {
            const sel = sectionContainers[sectionKey];
            if (!sel || !document.querySelector(sel)) {
                return;
            }
            deferred[sectionKey] = latestChange;
            anyVisible = true;
        });
        if (anyVisible) {
            showPill();
        }
    }

    function flushTimer() {
        timer = null;
        flushChanges(Object.keys(pendingNow));
    }

    /**
     * Takes the latest change per section from both the timer and the updates button.
     *
     * @param {string[]} keys the sections released together
     * @param {Element | null} [releasedFocus] the focused control of the settled form
     */
    function flushChanges(keys, releasedFocus = null) {
        /** @type {Record<string, SectionChange>} */
        const ready = {};
        let nowDeferred = false;
        /** @param {string} k the section to release if it is ready */
        function take(k) {
            const pending = pendingNow[k];
            delete pendingNow[k];
            const change =
                !pending || deferred[k] > pending.generation
                    ? { generation: deferred[k], releasedFocus }
                    : pending;
            if (sectionBusy(k, change.releasedFocus)) {
                deferred[k] = change.generation;
                nowDeferred = true;
            } else {
                delete deferred[k];
                ready[k] = change;
            }
        }
        keys.forEach(take);
        const waiting = Object.keys(pendingNow);
        if (waiting.length) {
            const targets = new Set(Object.keys(ready).map((key) => sectionContainers[key]));
            for (const key of waiting) {
                if (targets.has(sectionContainers[key]) && !signalSections.includes(key)) take(key);
            }
        }
        refresh(ready);
        if (nowDeferred) {
            showPill();
        }
        hidePillIfEmpty();
    }

    /** @param {string} sectionKey the section to re-render after the coalescing delay */
    function schedule(sectionKey) {
        pendingNow[sectionKey] = { generation: latestChange, releasedFocus: null };
        scheduleFlush();
    }

    /** Starts one coalescing window while this receiver has changes left. */
    function scheduleFlush() {
        if (!timer && Object.keys(pendingNow).length) {
            timer = setTimeout(flushTimer, coalesceMs + Math.random() * coalesceMs);
        }
    }

    /** @param {string[] | null | undefined} incomingSections the changed sections, all if empty */
    function apply(incomingSections) {
        const keys =
            Array.isArray(incomingSections) && incomingSections.length
                ? incomingSections
                : allSections;
        latestChange += 1;
        let anyDeferred = false;
        (cfg.expand?.(keys) ?? keys).forEach((sectionKey) => {
            const sel = sectionContainers[sectionKey];
            if (!sel || !document.querySelector(sel)) {
                return;
            }
            if (sectionBusy(sectionKey)) {
                deferred[sectionKey] = latestChange;
                anyDeferred = true;
            } else {
                schedule(sectionKey);
            }
        });
        if (anyDeferred) {
            showPill();
        }
    }

    /**
     * Tracks the changes a swap covers and keeps a live read from cancelling the page's own swap.
     *
     * @param {string} [container] the swap target's selector
     * @param {() => void} [onInterrupted] rechecks the keys of a displaced live read
     * @returns {(refreshed: string[]) => void} drops the covered changes of the sections that were
     *     re-rendered; a change that arrived meanwhile stays
     */
    function beginRefresh(container, onInterrupted) {
        const covered = latestChange;
        const target = container && document.querySelector(container);
        const release = target ? beginRead(target, onInterrupted) : null;
        return (refreshed) => {
            refreshed.forEach((sectionKey) => {
                if (pendingNow[sectionKey]?.generation <= covered) delete pendingNow[sectionKey];
                if (deferred[sectionKey] <= covered) delete deferred[sectionKey];
            });
            release?.();
            hidePillIfEmpty();
        };
    }

    /** @type {NonNullable<KrtReceiverConfig['events']>} */
    const events = (cfg && cfg.events) || {};
    if (events.changed) {
        document.addEventListener(events.changed, (ev) => {
            const detail = /** @type {CustomEvent<{sections?: string[]} | null>} */ (ev).detail;
            apply(detail ? detail.sections : null);
        });
    }
    if (events.resync) {
        document.addEventListener(events.resync, () => {
            apply(null);
        });
    }
    document.addEventListener(UNSAVED_CLEARED_EVENT, (event) => {
        const detail = /** @type {CustomEvent<{form?: HTMLFormElement} | null>} */ (event).detail;
        flushReadyDeferred(detail && detail.form ? detail.form : null);
    });

    /** @type {{unsubscribe(): void} | null} */
    let subscription = null;
    /** @type {string | null} */
    let room = null;

    /**
     * Subscribes to a topic room and drops the subscription of the previous one. The room the receiver
     * holds stays joined, so no refresh can lead to another join and so to another refresh.
     *
     * @param {string | null | undefined} topic the topic room, or nothing to stay unsubscribed
     */
    function retarget(topic) {
        const wanted = topic || null;
        if (wanted === room) return;
        if (timer !== null) clearTimeout(timer);
        timer = null;
        pendingNow = {};
        if (Object.keys(deferred).length) {
            deferred = {};
            hidePillIfEmpty();
        }
        room = wanted;
        subscription?.unsubscribe();
        subscription = null;
        if (!topic) return;
        subscription = syncSocket.subscribe(
            topic,
            {
                onChanged(sections) {
                    apply(sections);
                },
                onResync() {
                    apply(null);
                },
                onDenied() {
                    deferAllVisibleSections();
                },
            },
            {
                fallbackFirst: !!(cfg && cfg.fallbackFirst),
                since: oldestPartMark(allContainers()),
            },
        );
    }

    if (cfg && cfg.topic) {
        retarget(cfg.topic);
    }

    return { apply, beginRefresh, flushReadyDeferred: () => flushReadyDeferred(), retarget };
}

/** @type {KrtLiveSyncApi} */
export const krtLiveSync = {
    createReceiver,
    subscribe: syncSocket.subscribe,
    sendChanged: syncSocket.sendChanged,
    sendPresence: syncSocket.sendPresence,
    subscribedTopics: syncSocket.subscribedTopics,
};

window.krtLiveSync = krtLiveSync;
