// Copyright (C) 2026 flashsky1024
// SPDX-License-Identifier: AGPL-3.0-or-later
// The click hook still knows the original filename and can read a Blob before its URL is revoked.
(function () {
    if (window.__tkBlobHooked) return;
    window.__tkBlobHooked = 1;
    const objects = new Map();
    const create = window.URL.createObjectURL;
    const revoke = window.URL.revokeObjectURL;
    window.URL.createObjectURL = function (object) {
        const url = create.call(this, object);
        if (object instanceof Blob) objects.set(url, object);
        return url;
    };
    window.URL.revokeObjectURL = function (url) {
        objects.delete(url);
        return revoke.call(this, url);
    };

    function handle(anchor) {
        if (!anchor || !(anchor.hasAttribute ? anchor.hasAttribute('download') : anchor.download)) return false;
        const href = anchor.href || '';
        if (!/^(blob|data):/i.test(href)) return false;
        const name = String(anchor.download || '').trim();
        savePageFile(href, name, '', objects.get(href));
        return true;
    }

    document.addEventListener('click', event => {
        const path = event.composedPath ? event.composedPath() : [];
        const link = path.find(node => node.tagName === 'A') ||
            (event.target && event.target.closest && event.target.closest('a'));
        if (handle(link)) {
            event.preventDefault();
            event.stopPropagation();
        }
    }, true);
    const anchor = window.HTMLAnchorElement && window.HTMLAnchorElement.prototype;
    if (anchor) {
        const click = anchor.click;
        anchor.click = function () {
            if (this.isConnected || !handle(this)) return click.call(this);
        };
    }
})();
