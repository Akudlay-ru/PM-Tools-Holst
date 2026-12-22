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
        "#pm-tab[hidden]{display:none!important}",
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
    let folded = mode !== 0, queued = false;
    const panels = () => document.querySelector(".board-ui-panels-container");
    function render() {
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
