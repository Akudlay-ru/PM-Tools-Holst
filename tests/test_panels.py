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
const check = x => { n++; if(!x){ document.title = 'FAILED-'+n; throw new Error(n) } };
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
    q('.board-ui-panels-container').remove();
    boot(1,true);
    check(q('#pm-tab').hidden);
    document.title = 'PASSED-'+n;
},350);
</script>""".replace("__SCRIPT__", script)

with tempfile.TemporaryDirectory(prefix="pm-panels-") as work:
    page = Path(work) / "panels.html"
    page.write_text(html, encoding="utf-8")
    result = subprocess.run([browser, "--headless", "--no-first-run",
        "--disable-background-networking", "--user-data-dir=" + str(Path(work) / "profile"),
        "--window-size=1280,800", "--virtual-time-budget=1500", "--dump-dom", page.as_uri()],
        capture_output=True, timeout=30, check=True)
    title = result.stdout.decode("utf-8").split("<title>")[1].split("</title>")[0]
    print(title)
    if title != "PASSED-21":
        raise SystemExit(1)
