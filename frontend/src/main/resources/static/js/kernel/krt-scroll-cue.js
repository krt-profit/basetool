/** The rows that scroll sideways and fade at a clipped edge: tab strips and the map's filter chips. */
const ROWS = '.tab-nav, .map-top__row--chips';

/** The columns that scroll down and fade the same way: the sections beside the map. */
const COLUMNS = '.measure, .map-section';

const SCROLLERS = `${ROWS}, ${COLUMNS}`;

/**
 * Sets `is-clipped-start` and `is-clipped-end` on a row or column from its scroll position, so the
 * stylesheet fades exactly the edges behind which parts of it are hidden.
 *
 * @param {HTMLElement} scroller the row or column
 */
function markClippedEdges(scroller) {
    const [max, passed] = scroller.matches(COLUMNS)
        ? [scroller.scrollHeight - scroller.clientHeight, scroller.scrollTop]
        : [scroller.scrollWidth - scroller.clientWidth, Math.abs(scroller.scrollLeft)];
    scroller.classList.toggle('is-clipped-start', max > 1 && passed > 1);
    scroller.classList.toggle('is-clipped-end', max > 1 && passed < max - 1);
}

/**
 * Keeps the clipped-edge marks of every such row and column current across scrolling, resizes and
 * parts that come and go, for those of the page and those a fragment swap brings in.
 */
export function initScrollCues() {
    /** @type {WeakSet<HTMLElement>} */
    const followed = new WeakSet();
    const sizes = new ResizeObserver((entries) => {
        for (const { target } of entries) {
            const scroller = target.closest(SCROLLERS);
            if (scroller instanceof HTMLElement) markClippedEdges(scroller);
        }
    });
    const parts = new MutationObserver((changes) => {
        for (const { target, removedNodes, addedNodes } of changes) {
            for (const part of removedNodes) if (part instanceof Element) sizes.unobserve(part);
            for (const part of addedNodes) if (part instanceof Element) sizes.observe(part);
            if (target instanceof HTMLElement) markClippedEdges(target);
        }
    });

    /** @param {ParentNode} root the document, or a container whose content was just swapped */
    function follow(root) {
        for (const scroller of root.querySelectorAll(SCROLLERS)) {
            if (!(scroller instanceof HTMLElement) || followed.has(scroller)) continue;
            followed.add(scroller);
            scroller.addEventListener('scroll', () => markClippedEdges(scroller), {
                passive: true,
            });
            sizes.observe(scroller);
            parts.observe(scroller, { childList: true });
            for (const part of scroller.children) sizes.observe(part);
            markClippedEdges(scroller);
        }
    }

    follow(document);
    document.addEventListener('krt:swapped', (event) => {
        const container = event.detail.container;
        if (container) follow(container);
    });
}
