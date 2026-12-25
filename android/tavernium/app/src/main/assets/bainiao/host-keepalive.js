// Copyright (C) 2026 flashsky1024
// SPDX-License-Identifier: AGPL-3.0-or-later
// Adapted from Tavernium 2.1.5. The native heartbeat runs even when page timers are throttled.
(function () {
    if (window.__tkHb) {
        if (window.__tkHbPing) window.__tkHbPing();
        return;
    }
    window.__tkHb = 1;
    try {
        const visible = { get: () => 'visible', configurable: true };
        const shown = { get: () => false, configurable: true };
        Object.defineProperties(document, {
            visibilityState: visible, hidden: shown, hasFocus: { value: () => true, configurable: true },
        });
        if (document.webkitHidden !== undefined) {
            Object.defineProperties(document, { webkitVisibilityState: visible, webkitHidden: shown });
        }
        window.hasFocus = () => true;
        const block = event => event.stopImmediatePropagation();
        for (const type of ['visibilitychange', 'webkitvisibilitychange']) {
            window.addEventListener(type, block, true);
            document.addEventListener(type, block, true);
        }
        window.addEventListener('blur', block, true);
        window.addEventListener('pagehide', block, true);
        if (window.screen && window.screen.orientation) {
            window.screen.orientation.lock = () => Promise.resolve();
            window.screen.orientation.unlock = () => {};
        }
    } catch (error) { console.log('[TavernKeep] visibility hook', error); }

    const active = new Set();
    const MAX_HOLD = 30 * 60 * 1000, UNREAD = 5 * 60 * 1000, TICK = 15000;
    let lastCall = -Infinity;

    function signal() {
        const now = Date.now();
        if (now - lastCall < TICK) return;
        lastCall = now;
        try { bridge.noteNetActivity(); } catch (_) {}
    }

    function begin() {
        const request = { start: Date.now(), unreadSince: null };
        active.add(request);
        signal();
        return request;
    }

    function end(request) {
        if (!active.delete(request) || active.size) return;
        lastCall = -Infinity;
        try { bridge.netIdle(); } catch (_) {}
    }

    // Luker may finish the HTTP request as soon as it hands the job to its socket.
    // Follow the host's generation independently of which fetch wrapper ran first.
    let generation = null, expired = false, bound = false, isGenerating;
    function startGeneration(type, options, dryRun) {
        if (dryRun || type === 'quiet' || generation) return;
        expired = false;
        generation = begin();
    }
    function finishGeneration() {
        if (generation) end(generation);
        generation = null;
    }
    function bindGeneration() {
        if (bound || !window.__lukerDelivery) return;
        try {
            const context = window.SillyTavern?.getContext();
            const types = context?.eventTypes || context?.event_types;
            const source = context?.eventSource;
            if (typeof context?.isGenerating === 'function') isGenerating = context.isGenerating;
            if (!source?.on || !types?.GENERATION_STARTED || !types.GENERATION_ENDED) return;
            bound = true;
            source.on(types.GENERATION_STARTED, startGeneration);
            source.on(types.GENERATION_ENDED, finishGeneration);
            if (types.GENERATION_STOPPED) source.on(types.GENERATION_STOPPED, finishGeneration);
        } catch (_) { /* Host still initializing. */ }
    }
    function syncGeneration(now) {
        bindGeneration();
        if (!isGenerating) return;
        try {
            if (isGenerating()) {
                if (!expired && !generation) startGeneration();
                if (generation) generation.observed = true;
            } else {
                expired = false;
                // STARTED may fire before the send flag is set.
                if (generation && (generation.observed || now - generation.start >= 60000)) finishGeneration();
            }
        } catch (_) { /* Event tracking still works without a runtime flag. */ }
    }

    // The native tick can reach a throttled page while its JS intervals are
    // delayed. Use Luker's own probe during a background reply and on return.
    function deliveryState(resume, backgroundTick) {
        try {
            const client = window.__lukerDelivery;
            if (typeof client?.isConnected !== 'function') return 0;
            const connected = client.isConnected();
            if (resume) {
                if (connected) client.probeConnection?.('qianjisan:resume');
                else client.forceReconnect?.('qianjisan:resume');
            } else if (backgroundTick && generation) {
                client.probeConnection?.('qianjisan:background');
            }
            return connected ? 4 : 8;
        } catch (_) { return 0; }
    }

    window.__tkHbPing = function (resume = false, backgroundTick = false) {
        const now = Date.now();
        syncGeneration(now);
        for (const request of active) {
            if (now - request.start >= MAX_HOLD ||
                (request.unreadSince !== null && now - request.unreadSince >= UNREAD)) {
                if (request === generation) {
                    expired = true;
                    generation = null;
                }
                end(request);
            }
        }
        if (active.size) signal();
        return (active.size ? 1 : 0) | (generation ? 2 : 0) | deliveryState(resume === true, backgroundTick === true);
    };

    // Observe only the response being read. Preserve native stream, reader and promise identities.
    function observe(object, key, after) {
        const original = object[key];
        if (typeof original !== 'function') return;
        Object.defineProperty(object, key, {
            configurable: true, writable: true,
            value: function (...args) {
                const result = original.apply(this, args);
                if (this === object) after(result);
                return result;
            },
        });
    }

    function trackResponse(response, request) {
        if (!response || !response.body) return end(request);
        // The proxy consumes the receipt via clone().json(). Only its outer
        // response has the request-id header and a readable reply stream.
        if (generation && response.headers?.get?.('x-luker-generation-id')
            && !response.headers.get('x-luker-request-id')) return end(request);
        request.unreadSince = Date.now();
        const finish = () => end(request);
        const progress = () => {
            request.unreadSince = null;
            if (active.has(request)) signal();
        };
        const consume = promise => {
            progress();
            promise.then(finish, finish);
        };
        const onRead = promise => {
            progress();
            promise.then(chunk => chunk.done ? finish() : progress(), finish);
        };
        function trackStream(stream) {
            // Both SillyTavern and Luker read eventStream.readable after pipeThrough.
            observe(stream, 'pipeThrough', next => { progress(); trackStream(next); });
            observe(stream, 'pipeTo', consume);
            observe(stream, 'cancel', consume);
            observe(stream, 'getReader', reader => {
                progress();
                observe(reader, 'read', onRead);
                observe(reader, 'cancel', consume);
            });
            if (Symbol.asyncIterator) observe(stream, Symbol.asyncIterator, iterator => {
                progress();
                observe(iterator, 'next', onRead);
                observe(iterator, 'return', consume);
            });
        }
        trackStream(response.body);
        for (const name of ['text', 'json', 'arrayBuffer', 'blob', 'formData', 'bytes']) {
            observe(response, name, consume);
        }
    }

    const fetch = window.fetch;
    if (fetch) window.fetch = function (...args) {
        if (!bound && window.__lukerDelivery) syncGeneration(Date.now());
        const request = begin();
        let result;
        try { result = fetch.apply(this || window, args); }
        catch (error) { end(request); throw error; }
        return result.then(response => {
            try { trackResponse(response, request); } catch (_) { end(request); }
            return response;
        }, error => { end(request); throw error; });
    };

    const xhr = window.XMLHttpRequest && window.XMLHttpRequest.prototype;
    if (xhr && xhr.send) {
        const send = xhr.send;
        xhr.send = function (...args) {
            const request = begin();
            const progress = () => { if (active.has(request)) signal(); };
            const finish = () => {
                if (this.removeEventListener) {
                    this.removeEventListener('progress', progress);
                    this.removeEventListener('loadend', finish);
                }
                end(request);
            };
            this.addEventListener('progress', progress);
            this.addEventListener('loadend', finish);
            try { return send.apply(this, args); }
            catch (error) { finish(); throw error; }
        };
    }
    window.__tkNetHooked = 1;
    syncGeneration(Date.now());
})();
