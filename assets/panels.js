// Executed only in the main Holst document. All settings are supplied by Android.
(function (mode, showZoom) {
    "use strict";
    if (location.origin !== "https://app.holst.so") return;
    if (window.__pmToolsPanels) {
        window.__pmToolsPanels.configure(mode, showZoom);
        return;
    }
    const root = document.documentElement;
    const css = document.createElement("style");
    css.textContent = [
        "html[data-pm-folded] .board-ui-panels-container{display:none!important}",
        "html[data-pm-hide-zoom] [data-pm-zoom]{display:none!important}",
        "#pm-tab{position:fixed;left:0;top:50%;transform:translateY(-50%);z-index:1000;" +
            "width:22px;height:104px;display:grid;place-items:center;touch-action:manipulation;" +
            "border:0;background:transparent;padding:0;cursor:pointer}",
        "#pm-tab::after{content:'';width:6px;height:66px;background:#7287b5;border-radius:6px;" +
            "box-shadow:0 0 0 1px #ffffffaf,0 1px 5px #142b4850;opacity:.85}",
        "#pm-tab[hidden],#pm-window[hidden]{display:none!important}",
        "[data-pm-shift]{translate:var(--pm-window-offset) 0!important}",
        "#pm-window{position:fixed;right:10px;display:flex;align-items:center;padding:2px;box-sizing:border-box;" +
            "height:44px;width:88px;border-radius:10px;border:1px solid #dfe1e8;background:#fff;color:#2c3450;" +
            "box-shadow:0 1px 5px #142b4812;z-index:990;overflow:hidden}",
        "#pm-window[data-dark]{background:#252527;color:#eee;border-color:#424246}",
        "#pm-window button{display:grid;place-items:center;flex:1;height:100%;border:0;border-radius:7px;" +
            "color:inherit;background:transparent;cursor:pointer;touch-action:manipulation;padding:0}",
        "#pm-window button:hover,#pm-window button:active{background:#8494b226}",
        "#pm-window button:last-child:hover,#pm-window button:last-child:active{background:#c42b1c;color:white}",
        "#pm-settings,#pm-minimize,#pm-exit{display:flex;align-items:center;gap:12px;width:100%;padding:10px 12px;" +
            "border:0;border-top:1px solid #8892a333;background:transparent;color:inherit;" +
            "font:inherit;text-align:left;cursor:pointer;min-height:44px;touch-action:manipulation}",
        "#pm-settings:active,#pm-settings:hover,#pm-minimize:active,#pm-minimize:hover,#pm-exit:active,#pm-exit:hover{background:#8494b226}"
    ].join("\n");
    document.head.appendChild(css);
    const tab = document.createElement("button");
    tab.type = "button";
    tab.id = "pm-tab";
    tab.hidden = true;
    document.body.appendChild(tab);
    const controls = document.createElement("div");
    controls.id = "pm-window";
    controls.hidden = true;
    controls.setAttribute("role", "group");
    controls.setAttribute("aria-label", "Окно приложения");
    for (const [command, label, path] of [
        ["minimize", "Свернуть", "M4 12H20"],
        ["exit", "Выход из приложения", "M5 5L19 19M19 5L5 19"]
    ]) {
        const button = document.createElement("button");
        button.type = "button";
        button.title = label;
        button.setAttribute("aria-label", label);
        button.innerHTML = '<svg aria-hidden="true" width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><path d="' + path + '"/></svg>';
        button.addEventListener("click", e => {
            e.preventDefault();
            e.stopPropagation();
            location.href = "pmtools-holst://" + command;
        });
        controls.appendChild(button);
    }
    document.body.appendChild(controls);
    const shifted = new Set();
    function unshiftTools() {
        for (const el of shifted) el.removeAttribute("data-pm-shift");
        shifted.clear();
    }
    function placeWindow(boxes, visible, dark) {
        controls.hidden = true;
        if (!visible || innerWidth < 130 || innerHeight < 110) return;
        // The layout row spans the viewport, including the empty gap between
        // toolbars. Measure its children rather than reserving the whole row.
        for (const el of boxes) {
            const b = el.getBoundingClientRect();
            if (b.top >= 56 || b.bottom <= 0 || b.height > 112 || el.matches("button,[role=button]")) continue;
            const style = getComputedStyle(el);
            if (style.backgroundColor !== "rgba(0, 0, 0, 0)" || style.backgroundImage !== "none") continue;
            if (!el.childElementCount) {
                if (style.flexGrow > 0 && !el.textContent.trim() && !el.hasAttribute("aria-label"))
                    boxes.delete(el);
                continue;
            }
            if (b.width < innerWidth * .6 && !(style.flexGrow > 0)) continue;
            boxes.delete(el);
            for (const child of el.children) {
                const r = child.getBoundingClientRect();
                if (r.width && r.height && getComputedStyle(child).visibility !== "hidden") boxes.add(child);
            }
        }
        const top = new Set();
        for (const el of boxes) {
            let group = el;
            for (let node = el.parentElement; node && node !== document.body; node = node.parentElement) {
                const b = node.getBoundingClientRect();
                if (b.height && b.height <= 84 && b.top < 56 && b.left > innerWidth * .50)
                    group = node;
            }
            const b = group.getBoundingClientRect();
            if (b.width && b.bottom > 0 && b.top < 56 && b.height <= 84) top.add(group);
        }
        let leftEnd = 0, rightStart = innerWidth, rightEnd = 0;
        for (const el of top) {
            const b = el.getBoundingClientRect();
            if (b.left > innerWidth * .50) {
                shifted.add(el);
                rightStart = Math.min(rightStart, b.left);
                rightEnd = Math.max(rightEnd, b.right);
            } else leftEnd = Math.max(leftEnd, b.right);
        }
        // Reserve 88px for both buttons, 10px at the edge and an 8px gap.
        // Holst can have 0, 8 or 12px of padding already on the right.
        const shift = Math.ceil(rightEnd - (innerWidth-106));
        let y = 10;
        if (shift > 0 && rightStart-leftEnd >= shift+8 && CSS.supports("translate","-1px 0")) {
            root.style.setProperty("--pm-window-offset", -shift + "px");
            let topEdge = Infinity, bottomEdge = 0;
            for (const el of shifted) {
                const b = el.getBoundingClientRect();
                topEdge = Math.min(topEdge,b.top);
                bottomEdge = Math.max(bottomEdge,b.bottom);
            }
            y = Math.max(4,Math.round((topEdge+bottomEdge-44)/2));
            for (const el of shifted) el.setAttribute("data-pm-shift", "");
        } else shifted.clear();
        // In a narrow window put the pair immediately below the existing toolbar.
        const rightBoxes = [...boxes].map(el => el.getBoundingClientRect())
            .filter(b => b.right > innerWidth-106 && b.width && b.height && b.bottom > 0 &&
                !(b.width > innerWidth*.65 && b.height > innerHeight*.65)).sort((a,b) => a.top-b.top);
        for (const b of rightBoxes) {
            if (b.top >= y+52) break;
            y = Math.max(y, Math.ceil(b.bottom)+8);
        }
        if (y+44 > innerHeight-8 || y > innerHeight*.45) { unshiftTools(); return; }
        controls.style.top = y + "px";
        controls.toggleAttribute("data-dark", dark);
        controls.hidden = false;
        boxes.add(controls);
    }
    let folded = mode !== 0, queued = false;
    const panels = () => document.querySelector(".board-ui-panels-container");
    // Send geometry only. The native tab titles and links never enter the page.
    let port, last = "", pending = 0;
    const observed = new Set();
    function queueLayout() {
        if (port && !pending) pending = setTimeout(report, 32);
    }
    const resize = typeof ResizeObserver === "function" ? new ResizeObserver(queueLayout) : null;
    function report() {
        pending = 0;
        if (!port) return;
        unshiftTools();
        const container = panels();
        const dialog = [...document.querySelectorAll('[role=menu], [role=dialog], [aria-modal=true], dialog[open], [data-radix-menu-content]')]
            .some(e => e.getClientRects().length && getComputedStyle(e).visibility !== "hidden");
        const board = container || document.querySelector(".boardContainer canvas");
        const boxes = new Set();
        let dark = false;
        if (board && !dialog) {
            const elements = document.querySelectorAll(
                ".board-ui-panels-container > *, .board-ui-panels-container button, " +
                ".board-ui-panels-container [role=button], .board-ui-panels-container [data-testid], " +
                ".board-wrapper button, [role=toolbar], #pm-tab, [data-pm-zoom]");
            for (const el of elements) {
                if (!el.getClientRects().length || getComputedStyle(el).visibility === "hidden") continue;
                let group = el;
                for (let node = el; node && node !== container && node !== document.body; node = node.parentElement) {
                    const b = node.getBoundingClientRect();
                    if (b.width > innerWidth * .65 && b.height > innerHeight * .65) break;
                    const style = getComputedStyle(node);
                    const rgb = style.backgroundColor.match(/[\d.]+/g);
                    if (rgb && (rgb.length === 3 || +rgb[3] > .7)) {
                        group = node;
                        if (+rgb[0] < 95 && +rgb[1] < 95 && +rgb[2] < 105) dark = true;
                    }
                }
                boxes.add(group);
            }
        }
        placeWindow(boxes, !!board && !dialog && !folded, dark);
        if (resize) {
            for (const el of observed) if (!boxes.has(el)) { resize.unobserve(el); observed.delete(el); }
            for (const el of boxes) if (!observed.has(el)) { resize.observe(el); observed.add(el); }
        }
        const data = [innerWidth, innerHeight, board && !dialog ? 1 : 0, dark ? 1 : 0];
        for (const el of boxes) {
            const b = el.getBoundingClientRect();
            if (!b.width || !b.height || b.right <= 0 || b.bottom <= 0 ||
                    b.left >= innerWidth || b.top >= innerHeight ||
                    (b.width > innerWidth * .65 && b.height > innerHeight * .65)) continue;
            if (data.length >= 516) { data[2] = 0; break; }
            data.push(Math.floor(b.left), Math.floor(b.top), Math.ceil(b.right), Math.ceil(b.bottom));
        }
        const json = JSON.stringify(data);
        if (json !== last) { last = json; port.postMessage(json); }
    }
    window.addEventListener("message", event => {
        if (event.data !== "holst-tab-layout" || !event.ports || !event.ports.length) return;
        if (port) port.close();
        port = event.ports[0];
        last = "";
        report();
    });
    window.addEventListener("resize", queueLayout);
    document.addEventListener("transitionend", queueLayout, true);
    document.addEventListener("animationend", queueLayout, true);
    function render() {
        queueLayout();
        const present = !!panels();
        root.toggleAttribute("data-pm-folded", present && folded && mode !== 0);
        root.toggleAttribute("data-pm-hide-zoom", present && !showZoom);
        tab.hidden = !present || mode !== 1 || !folded;
        tab.setAttribute("aria-label", "Показать инструменты");
    }
    function reveal() {
        if (mode === 0 || !panels()) return;
        folded = !folded;
        render();
    }
    tab.addEventListener("click", reveal);
    document.addEventListener("pointerdown", e => {
        if (mode && !folded && e.target.closest(".boardContainer canvas, .boardContainer")
                && !document.querySelector('[role=menu], [role=dialog]')) {
            folded = true;
            render();
        }
    }, true);
    function insertSettings() {
        for (const menu of document.querySelectorAll('[role="menu"],[data-radix-menu-content]')) {
            if (menu.querySelector("#pm-settings")) continue;
            const items = Array.from(menu.querySelectorAll('[role^="menuitem"]'));
            const anchor = items.find(row => /^MCP\s*\//i.test(row.textContent.trim()));
            if (!anchor && !(items.length >= 4 &&
                /История версий|Version history/i.test(menu.textContent) &&
                /Экспорт|Export|Сетка|Grid/i.test(menu.textContent))) continue;
            const commands = [
                ["settings", "Настройки", '<path d="M3 6h5m5 0h8M3 12h10m5 0h3M3 18h3m5 0h10"/><circle cx="10.5" cy="6" r="2.4"/><circle cx="15.5" cy="12" r="2.4"/><circle cx="8.5" cy="18" r="2.4"/>'],
                ["minimize", "Свернуть", '<path d="M4 17h16"/>'],
                ["exit", "Выход из приложения", '<path d="M10 4H4v16h6M10 12h11m-5-5 5 5-5 5"/>']
            ];
            let previous = anchor;
            for (const [command, label, icon] of commands) {
                const button = document.createElement("button");
                button.id = "pm-" + command;
                button.type = "button";
                button.setAttribute("role", "menuitem");
                button.innerHTML = '<svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">' + icon + '</svg><span>' + label + '</span>';
                button.addEventListener("click", e => {
                    e.preventDefault();
                    e.stopPropagation();
                    menu.dispatchEvent(new KeyboardEvent("keydown", {key:"Escape",code:"Escape",bubbles:true}));
                    location.href = "pmtools-holst://" + command;
                });
                if (previous) previous.after(button);
                else menu.appendChild(button);
                previous = button;
            }
        }
    }
    function markZoom() {
        const container = panels();
        if (!container || showZoom || folded || container.querySelector("[data-pm-zoom]")) return;
        for (const el of container.querySelectorAll("button,[role=button],span,div")) {
            if (!/^\s*<?\s*\d{1,4}\s*%\s*$/.test(el.textContent)) continue;
            let group = el;
            for (let p = el; p && p !== container; p = p.parentElement) {
                const r = p.getBoundingClientRect();
                if (r.width > 420 || r.height > 100) break;
                if (r.width && r.height && r.bottom > innerHeight * 0.6) group = p;
            }
            if (group !== el || el.getBoundingClientRect().bottom > innerHeight * 0.6) {
                group.setAttribute("data-pm-zoom", "");
                break;
            }
        }
    }
    function refresh() {
        queued = false;
        render();
        if (panels()) { insertSettings(); markZoom(); }
    }
    const watch = new MutationObserver(() => {
        if (!queued) { queued = true; setTimeout(refresh, 40); }
    });
    watch.observe(document.body, {subtree:true, childList:true});
    const visibility = new MutationObserver(changes => {
        if (!port) return;
        if (changes.some(c => c.target.closest(".board-ui-panels-container, [role=toolbar], [role=menu], [role=dialog]")))
            queueLayout();
    });
    visibility.observe(document.body, {subtree:true, attributes:true, attributeFilter:["hidden", "class", "style", "aria-expanded"]});
    window.__pmToolsPanels = {
        configure(next, zoom) {
            if (mode !== next) folded = next !== 0;
            mode = next;
            showZoom = zoom;
            refresh();
        },
        edge() { if (mode === 2) reveal(); }
    };
    refresh();
})
