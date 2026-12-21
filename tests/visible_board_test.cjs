const fs = require("node:fs");
const vm = require("node:vm");
const assert = require("node:assert/strict");
const java = fs.readFileSync("src/HolstActivity.java", "utf8");
const literal = java.split("private static final String VISIBLE_BOARD =")[1].split("private void cancelShot")[0];
const source = [...literal.matchAll(/"([^"]*)"/g)].map(m => m[1]).join("");
const rule = new vm.Script(source);
const canvas = {clientWidth: 1100, clientHeight: 710, getClientRects: () => [1]};
let checks = 0;
function test(expected, {hidden=false, active=false, canvases=[canvas], dialogs=[]} = {}) {
    const document = {hidden, activeElement: {matches: () => active},
        querySelectorAll: selector => selector === "canvas" ? canvases : dialogs};
    assert.equal(rule.runInNewContext({document, innerWidth:1200, innerHeight:800,
        getComputedStyle: e => ({visibility:e.visibility || "visible"})}), expected);
    ++checks;
}
test(true);
test(false, {hidden:true});
test(false, {active:true});
test(false, {canvases:[]});
test(false, {canvases:[{...canvas,clientWidth:100}]});
test(false, {canvases:[{...canvas,visibility:"hidden"}]});
test(false, {dialogs:[canvas]});
test(true, {dialogs:[{getClientRects: () => []}]});
console.log("Passed " + checks + " snapshot visibility checks with simulated page states");
