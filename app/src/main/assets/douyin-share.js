async ({ name, avatar, group, path, otherNames = [] }, resultKey) => {
    if (location.origin !== 'https://www.douyin.com' || location.pathname !== path) return;
    const results = window.androidShareResults ||= Object.create(null);
    const wait = ms => new Promise(resolve => setTimeout(resolve, ms));
    const normalize = value => String(value).replace(/\s+/g, '').replace(/｜/g, '|');
    const uniqueName = !otherNames.some(other => normalize(other) === normalize(name));
    const leaves = (root, label) => Array.from(root.querySelectorAll('*')).filter(element =>
        element.children.length === 0 && normalize(element.textContent) === normalize(label) &&
        element.getBoundingClientRect().width > 0);
    const imageId = url => {
        if (!url) return '';
        try {
            const file = new URL(url, location.href).pathname.split('/').pop();
            return file.split(/[~.]/)[0];
        } catch (_) { return ''; }
    };
    const panel = () => {
        let heading = leaves(document, '分享给朋友')[0];
        while (heading && !heading.querySelector('input')) heading = heading.parentElement;
        return heading;
    };
    const findButton = root => {
        const wantedAvatar = imageId(avatar);
        const names = leaves(root, name);
        const pictures = wantedAvatar ? Array.from(root.querySelectorAll('img'))
            .filter(img => imageId(img.currentSrc || img.src) === wantedAvatar || imageId(img.src) === wantedAvatar) : [];
        const byName = new Set(), byAvatar = new Set();
        for (const anchor of [...names, ...pictures]) {
            for (let row = anchor.parentElement; row && row !== root; row = row.parentElement) {
                const actions = leaves(row, '分享');
                if (!actions.length) continue;
                if (actions.length !== 1) break;
                const groupLabel = leaves(row, '群聊').length > 0;
                if (groupLabel && !group) break;
                if (pictures.includes(anchor)) byAvatar.add(actions[0]);
                if (names.includes(anchor) && group === groupLabel) byName.add(actions[0]);
                break;
            }
        }
        const exact = [...byAvatar].filter(button => byName.has(button));
        if (exact.length === 1) return exact[0];
        if (exact.length > 1 || byAvatar.size > 1 || byName.size > 1) return null;
        if (byAvatar.size && byName.size && [...byAvatar][0] !== [...byName][0]) return null;
        return [...byAvatar][0] || (uniqueName ? [...byName][0] : null);
    };
    const isSend = raw => {
        try {
            const url = new URL(raw, location.href);
            return url.origin === 'https://imapi.douyin.com' &&
                ['/v1/message/send', '/v1/message/send/'].includes(url.pathname);
        } catch (_) { return false; }
    };
    const unconfirmed = '抖音未确认发送，请先在会话里查看结果';
    const readStatus = data => {
        if (!(data instanceof ArrayBuffer)) {
            if (typeof data === 'string') data = JSON.parse(data);
            return data?.status_code ?? data?.statusCode;
        }
        const bytes = new Uint8Array(data);
        let offset = 0, status;
        const varint = () => {
            let value = 0;
            for (let shift = 0; shift < 70 && offset < bytes.length; shift += 7) {
                const n = bytes[offset++];
                value += (n & 127) * 2 ** shift;
                if (n < 128) return value;
            }
            throw new Error('truncated receipt');
        };
        while (offset < bytes.length) {
            const key = varint(), wire = key % 8, field = Math.floor(key / 8);
            if (wire === 0) {
                const value = varint();
                if (field === 3) status = value;
            } else if (wire === 2) {
                const length = varint();
                offset += length;
            } else if (wire === 1) offset += 8;
            else if (wire === 5) offset += 4;
            else throw new Error('unsupported receipt');
        }
        return offset === bytes.length ? status : undefined;
    };
    const finish = (ok, message) => { results[resultKey] = { ok, message }; };
    const readReceipt = async (httpStatus, body) => {
        if (httpStatus < 200 || httpStatus >= 300) {
            return finish(false, '抖音发送请求失败，请稍后重试');
        }
        try {
            let data = await body();
            if (data instanceof Blob) data = await data.arrayBuffer();
            const status = readStatus(data);
            if (status == null) return finish(false, unconfirmed);
            finish(Number(status) === 0, Number(status) === 0 ? '已分享' : '抖音拒绝了本次分享');
        } catch (_) { finish(false, unconfirmed); }
    };
    const findShareIcon = () => document.querySelector('[data-e2e="video-share-icon-container"]');
    const scrollPanel = root => {
        const list = Array.from(root.querySelectorAll('*')).find(element =>
            element.scrollHeight > element.clientHeight + 10 && /auto|scroll/.test(getComputedStyle(element).overflowY));
        if (!list) return;
        const step = Math.max(60, list.clientHeight * 0.75);
        list.scrollTop += step;
    };
    try {
        let icon = findShareIcon();
        for (let i = 0; i < 200 && !icon; i++) {
            await wait(100);
            icon = findShareIcon();
        }
        if (!icon) return finish(false, '抖音视频页没有加载出分享按钮');
        document.querySelectorAll('video').forEach(video => { video.muted = true; video.pause(); });
        const hover = () => {
            const rect = icon.getBoundingClientRect();
            for (const type of ['pointerover', 'pointerenter', 'mouseover', 'mouseenter', 'mousemove']) {
                icon.dispatchEvent(new MouseEvent(type, { bubbles: !type.endsWith('enter'), cancelable: true, view: window,
                    clientX: rect.left + rect.width / 2, clientY: rect.top + rect.height / 2 }));
            }
        };
        const started = performance.now();
        let button, clicked = false, sawPanel = false, lastHover = -200, lastScroll = 0;
        for (let i = 0; i < 400 && !button; i++) {
            const root = panel(), elapsed = performance.now() - started;
            if (!root && elapsed - lastHover >= 200) {
                if (!clicked && elapsed >= 2000) { icon.click(); clicked = true; }
                else hover();
                lastHover = elapsed;
            } else if (root) {
                sawPanel = true;
                button = findButton(root);
                if (!button && elapsed >= 350 && elapsed - lastScroll >= 150) {
                    scrollPanel(root);
                    lastScroll = elapsed;
                }
            }
            if (!button) await wait(50);
        }
        if (!button) return finish(false, sawPanel ? '在抖音分享面板中未找到可确认的会话' : '抖音网页分享面板未打开');

        const originalFetch = window.fetch;
        const open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
        const shareRequests = new WeakSet();
        let captured = false;
        window.fetch = function (input) {
            const request = originalFetch.apply(this, arguments);
            if (!captured && isSend(input?.url ?? input)) {
                captured = true;
                request.then(response => readReceipt(response.status, () => {
                    const copy = response.clone();
                    return copy.headers.get('content-type')?.includes('json') ? copy.json() : copy.arrayBuffer();
                }), () => finish(false, unconfirmed));
            }
            return request;
        };
        XMLHttpRequest.prototype.open = function (method, url) {
            if (isSend(url)) shareRequests.add(this);
            else shareRequests.delete(this);
            return open.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function () {
            if (!captured && shareRequests.has(this)) {
                captured = true;
                this.addEventListener('loadend', () => readReceipt(this.status, () => this.response), { once: true });
            }
            return send.apply(this, arguments);
        };
        try {
            button.click();
            for (let i = 0; i < 200 && !results[resultKey]; i++) await wait(100);
            if (!results[resultKey]) finish(false, captured ? unconfirmed : '抖音网页没有发起发送，请重新打开分享面板后重试');
        } finally {
            window.fetch = originalFetch;
            XMLHttpRequest.prototype.open = open;
            XMLHttpRequest.prototype.send = send;
        }
    } catch (_) { finish(false, '暂时无法完成分享'); }
}
