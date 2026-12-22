"""Exercise the controls against an offline Holst-shaped page with a headless browser."""
from pathlib import Path
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
script = (root / "assets/panels.js").read_text(encoding="utf-8")
browser = os.environ.get("CHROME", r"C:\Program Files\Google\Chrome\Application\chrome.exe")
html = """<!doctype html><meta charset="utf-8"><title>RUNNING</title>
<style>.board-ui-panels-container{display:contents}#zoom{position:fixed;bottom:15px;right:15px}</style>
<body><div class="board-wrapper"><div class="board-ui-panels-container"><button>Tools</button>
<div id="zoom"><button>-</button><button>100%</button><button>+</button></div></div>
<div class="boardContainer"><canvas></canvas></div></div>
<section role="menu"><div role="menuitem" id="mcp">MCP / Подключить ИИ-агента</div></section>
<script>
const loc = {origin:'https://app.holst.so'};
const install = (location) => __SCRIPT__;
const boot = install(loc);
const q = x => document.querySelector(x);
let n = 0;
const errors = [];
const check = (x,why) => { n++; if(!x) errors.push(why || n) };
const hidden = () => getComputedStyle(q('.board-ui-panels-container')).display === 'none';
boot(0,true);
check(!hidden() && q('#pm-tab').hidden);
check(q('#mcp').nextElementSibling === q('#pm-settings'));
check(q('#pm-settings').textContent.trim() === 'Настройки');
q('#pm-settings').click();
check(loc.href === 'pmtools-holst://settings');
check(q('#pm-settings').nextElementSibling === q('#pm-minimize'));
check(q('#pm-minimize').textContent.trim() === 'Свернуть');
q('#pm-minimize').click();
check(loc.href === 'pmtools-holst://minimize');
check(q('#pm-minimize').nextElementSibling === q('#pm-exit'));
check(q('#pm-exit').textContent.trim() === 'Выход из приложения');
q('#pm-exit').click();
check(loc.href === 'pmtools-holst://exit');
q('section').remove();
boot(1,true);
check(hidden() && !q('#pm-tab').hidden);
q('#pm-tab').click();
check(!hidden() && q('#pm-tab').hidden);
q('canvas').dispatchEvent(new PointerEvent('pointerdown',{bubbles:true}));
check(hidden() && !q('#pm-tab').hidden);
boot(2,true);
check(hidden() && q('#pm-tab').hidden);
window.__pmToolsPanels.edge();
check(!hidden());
window.__pmToolsPanels.edge();
check(hidden());
boot(0,false);
check(!hidden() && getComputedStyle(q('#zoom')).display==='none');
boot(0,true);
check(getComputedStyle(q('#zoom')).display!=='none');
check(document.querySelectorAll('#pm-tab').length===1);
const menu=document.createElement('section');
menu.setAttribute('role','menu');
menu.innerHTML='<div role="menuitem">MCP / Connect AI agent</div>';
document.body.appendChild(menu);
setTimeout(()=>{
    check(!!menu.querySelector('#pm-settings'));
    let state;
    const channel = new MessageChannel();
    channel.port1.onmessage = e => { state = JSON.parse(e.data); };
    window.postMessage("holst-tab-layout", "*", [channel.port2]);
    const wait = ms => new Promise(resolve => setTimeout(resolve, ms));
    (async () => {
        await wait(100);
        check(state && state[2] === 0 && q("#pm-window").hidden);
        menu.remove();
        const tools = q('.board-ui-panels-container > button');
        tools.style.cssText="position:fixed;left:8px;top:10px;width:62px;height:340px;background:#242426";
        await wait(120);
        check(state[0] === innerWidth && state[1] === innerHeight);
        check(state[2] === 1 && state[3] === 1);
        check(state.slice(4,8).join() === '8,10,70,350');
        check(state.every(Number.isFinite));
        const win = q("#pm-window");
        check(!win.hidden && win.hasAttribute("data-dark"));
        win.children[0].click();
        check(loc.href === "pmtools-holst://minimize");
        win.children[1].click();
        check(loc.href === "pmtools-holst://exit");
        const right = document.createElement("div");
        right.style.cssText="position:fixed;top:10px;right:10px;width:336px;height:44px;background:white";
        right.innerHTML="<button>Share</button><button>Zoom</button>";
        q(".board-ui-panels-container").appendChild(right);
        await wait(130);
        check(right.getBoundingClientRect().right <= win.getBoundingClientRect().left-7);
        check(win.getBoundingClientRect().top === 10);
        right.style.width="75vw";
        await wait(120);
        check(win.getBoundingClientRect().top >= right.getBoundingClientRect().bottom+7);
        check(!right.hasAttribute("data-pm-shift"));
        right.remove();
        // The entire top row is a transparent layout container. Only the
        // controls at its ends occupy space, even with edge-to-edge padding.
        const row = document.createElement("div");
        row.style.cssText="position:fixed;inset:0 0 auto;display:flex;justify-content:space-between;height:60px;align-items:center";
        row.innerHTML='<div style="width:330px;height:44px;background:white"><button>Home</button></div>' +
            '<div style="display:flex;padding:8px"><div style="width:450px;height:44px;background:white">' +
            '<button>Share</button><button>Zoom</button></div></div>';
        q(".board-ui-panels-container").appendChild(row);
        const left = row.firstElementChild, group = row.lastElementChild;
        const aligned = () => group.getBoundingClientRect().right <= win.getBoundingClientRect().left-7 &&
            Math.abs(win.getBoundingClientRect().top-8) < 1;
        await wait(130);
        check(aligned());
        check(left.getBoundingClientRect().left === 0 && !row.hasAttribute("data-pm-shift"));
        check(!group.firstElementChild.hasAttribute("data-pm-shift"));
        check(state.slice(4).every((v,i,a) => i%4!==0 || a[i+2]-v < innerWidth-5));
        left.style.width="61vw";
        await wait(130);
        check(!group.hasAttribute("data-pm-shift") && win.getBoundingClientRect().top >= 66);
        left.style.width="330px";
        row.style.right="8px";
        await wait(130);
        check(aligned());
        const x = group.getBoundingClientRect().left;
        window.dispatchEvent(new Event('resize'));
        await wait(100);
        check(aligned() && x === group.getBoundingClientRect().left);
        boot(1,true);
        await wait(100);
        check(win.hidden && !group.hasAttribute('data-pm-shift'));
        boot(0,true);
        await wait(120);
        check(aligned());
        const space = document.createElement('div');
        space.style.cssText="flex:1;height:100%;pointer-events:none";
        left.after(space);
        await wait(120);
        check(aligned());
        // A transition on the host toolbar must never animate the reserved gap.
        const inset = () => win.getBoundingClientRect().left - group.getBoundingClientRect().right;
        check(inset() >= 16, "window clearance");
        check(win.firstElementChild.querySelector("path").getBBox().y >= 17, "low minimize line");
        let shifts = 0;
        const changes = new MutationObserver(list => shifts += list.length);
        changes.observe(group,{attributes:true,attributeFilter:["data-pm-shift"]});
        group.style.transition = "all 0.3s";
        for (let i=0; i<4; i++) {
            window.dispatchEvent(new Event('resize'));
            await wait(85);
            check(group.getBoundingClientRect().left===x && aligned(),"toolbar moves");
        }
        check(!shifts, "repeated repositioning");
        changes.disconnect();
        const popup = document.createElement('div');
        popup.setAttribute("role","menu");
        document.body.appendChild(popup);
        await wait(100);
        check(win.hidden && group.getBoundingClientRect().left===x,"menu moved toolbar");
        popup.remove();
        await wait(100);
        check(aligned(),"return from menu");
        row.remove();
        q("#zoom").remove();
        const topZoom = document.createElement('div');
        topZoom.style.cssText="position:fixed;top:8px;right:10px;height:44px;background:white;display:flex";
        topZoom.innerHTML='<button>Share</button><div style="display:flex"><button>−</button>' +
            '<button><span>1%</span></button><button>+</button></div><button>?</button>';
        q(".board-ui-panels-container").appendChild(topZoom);
        const shown = el => el.getClientRects().length > 0;
        boot(0,false);
        await wait(100);
        check(!shown(topZoom.querySelector("span")), "top zoom still shown");
        check(shown(topZoom.firstChild) && shown(topZoom.lastChild), "neighbour hidden");
        boot(0,true);
        await wait(100);
        check(shown(topZoom.querySelector("span")), "show zoom");
        boot(1,false);
        q("#pm-tab").click();
        await wait(100);
        check(!shown(topZoom.querySelector("span")), "zoom on reveal");
        topZoom.children[1].outerHTML='<div><button>−</button><button>37 %</button><button>+</button></div>';
        await wait(120);
        check(!shown(topZoom.children[1].children[1]),"zoom after redraw");
        boot(0,true);
        await wait(100);
        check(shown(topZoom.children[1].children[1]),"zoom restored");
        topZoom.children[1].outerHTML='<div><button><svg width="12"></svg></button><button>45%</button>' +
            '<button><svg width="12"></svg></button></div>';
        topZoom.querySelectorAll("svg").forEach(s=>s.setAttribute("height","12"));
        boot(0,false);
        await wait(100);
        check(shown(topZoom.firstChild) && shown(topZoom.lastChild), "icon zoom hid share");
        check(!shown(topZoom.children[1].children[1]), "icon zoom still shown");
        boot(0,true);
        topZoom.remove();
        tools.style.left='100px';
        await wait(100);
        check(state[4] === 100);
        boot(1,true);
        await wait(100);
        check(win.hidden && state[2] === 1 && state.length === 8 && state[4] === 0);
        boot(2,true);
        await wait(100);
        check(state[2] === 1 && state.length === 4);
        q('.board-ui-panels-container').remove();
        q('.boardContainer').remove();
        boot(1,true);
        await wait(100);
        check(q('#pm-tab').hidden);
        check(state[2] === 0);
        document.title = errors.length ? 'FAILED ' + errors.join(', ') : 'PASSED-'+n;
    })();
},350);
</script>""".replace("__SCRIPT__", script)

with tempfile.TemporaryDirectory(prefix="pm-panels-") as work:
    page = Path(work) / "panels.html"
    page.write_text(html, encoding="utf-8")
    result = subprocess.run([browser, "--headless", "--no-first-run",
        "--disable-background-networking", "--user-data-dir=" + str(Path(work) / "profile"),
        "--window-size=1280,800", "--virtual-time-budget=6000", "--dump-dom", page.as_uri()],
        capture_output=True, timeout=30, check=True)
    title = result.stdout.decode("utf-8").split("<title>")[1].split("</title>")[0]
    print(title)
    if title != "PASSED-64":
        raise SystemExit(1)
