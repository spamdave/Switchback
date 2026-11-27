// Expected networks for the parity test: node tools/proto_net.js docs/prototype/switchback.html scenarios.json
// Runs hikes (local XY metres) through the real prototype's buildNetwork and prints the network.
// usage: node proto_net.js <prototype.html> <scenarios.json>
const { chromium } = require('playwright');
const fs = require('fs');
(async () => {
  const [html, scen] = process.argv.slice(2);
  const scenarios = JSON.parse(fs.readFileSync(scen, 'utf8'));
  const origin = { lat: 45, lon: -122 };
  const toLL = (x, y) => ({ lat: origin.lat - y / 110540, lon: origin.lon + x / (Math.cos(origin.lat / (180 / Math.PI)) * 111320) });
  const b = await chromium.launch();
  const out = {};
  for (const [name, s] of Object.entries(scenarios)) {
    const hikes = s.hikes.map(h => ({
      id: h.id, name: h.id, note: '', date: h.date, hasAlt: h.hasAlt,
      pts: h.pts.map(p => { const q = toLL(p[0], p[1]); return [q.lat, q.lon, p[2], p[3], p[4] ? 1 : 0]; }),
      marks: (h.marks || []).map(m => { const q = toLL(m[0], m[1]); return [q.lat, q.lon, 3]; }),
      stubs: (h.stubs || []).map(m => { const q = toLL(m[0], m[1]); return [q.lat, q.lon, m[2]]; }),
      stats: { dist: 0, total: 0, moving: 0, gain: 0, high: 0, mov: 0, bw: 0 },
    }));
    const p = await b.newPage();
    await p.route(/^https?:/, r => r.abort());
    await p.addInitScript(([hk, o]) => { localStorage.setItem('sb:hikes2', JSON.stringify(hk)); localStorage.setItem('sb:geoOrigin', JSON.stringify(o)); }, [hikes, origin]);
    await p.goto('file://' + html);
    out[name] = await p.evaluate(() => {
      const N = window.__sb.NET;
      const r = v => Math.round(v * 10) / 10;
      return {
        nodes: N.nodes.map(n => ({ x: r(n.x), y: r(n.y), marked: n.marked, label: n.label, deg: N.edges.reduce((s, e) => s + (e.a === n) + (e.b === n), 0) })),
        edges: N.edges.map(e => ({ a: e.a.label, b: e.b.label, len: r(e.len), kind: e.kind, walked: e.walked.size, upAB: r(e.upAB || 0), upBA: r(e.upBA || 0), name: e.name })),
        stubs: N.stubs.map(s => ({ node: s.node.label, bearing: r(s.bearing) })), explored: N.explored,
      };
    });
    await p.close();
  }
  await b.close();
  console.log(JSON.stringify(out, null, 1));
})();
