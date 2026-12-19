// Terminal status dashboard: a tiny local proxy to Zebra and Zallet JSON-RPC.
// No dependencies (Node 16+). Run: node tools/dashboard/server.js  ->  http://127.0.0.1:8090
'use strict';
const http = require('http');
const https = require('https');
const fs = require('fs');
const path = require('path');

const PORT = Number(process.env.PORT || process.env.DASHBOARD_PORT || 8090);
const ZEBRA_URL = process.env.ZEBRA_RPC_URL || 'http://127.0.0.1:18232';
const EXPLORER = 'https://testnet.zcashexplorer.app';
const BACKEND = process.env.BACKEND_URL || 'http://127.0.0.1:8080';

function readEnv(file) {
  const out = {};
  try {
    for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
      const i = line.indexOf('=');
      if (i > 0) out[line.slice(0, i).trim()] = line.slice(i + 1).trim();
    }
  } catch (_) { /* missing file: wallet calls will report it */ }
  return out;
}
const zalletEnv = readEnv(path.join(__dirname, '..', '..', 'infra', 'zallet', 'rpc.env'));

function rpc(url, method, params, auth) {
  return new Promise((resolve) => {
    const body = JSON.stringify({ jsonrpc: '2.0', id: 1, method, params: params || [] });
    const u = new URL(url);
    const headers = { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) };
    if (auth) headers.Authorization = 'Basic ' + Buffer.from(auth).toString('base64');
    const req = http.request({ hostname: u.hostname, port: u.port, path: '/', method: 'POST', headers, timeout: 5000 }, (res) => {
      let data = '';
      res.on('data', (c) => (data += c));
      res.on('end', () => {
        try {
          const j = JSON.parse(data);
          resolve(j.error ? { error: j.error } : { result: j.result });
        } catch (_) {
          resolve({ error: { code: res.statusCode, message: 'HTTP ' + res.statusCode } });
        }
      });
    });
    req.on('timeout', () => req.destroy(new Error('timeout')));
    req.on('error', (e) => resolve({ error: { code: 'offline', message: e.message } }));
    req.end(body);
  });
}

// Network height from the public testnet explorer (highest /blocks/N link on its home page), cached 60 s.
let netCache = { height: null, at: 0 };
function networkHeight() {
  if (Date.now() - netCache.at < 60000) return Promise.resolve(netCache.height);
  return new Promise((resolve) => {
    const opts = { timeout: 8000, headers: { 'User-Agent': 'cash-to-zec-dashboard/0.1', Accept: 'text/html' } };
    const req = https.get(EXPLORER + '/', opts, (res) => {
      let html = '';
      res.on('data', (c) => (html += c));
      res.on('end', () => {
        const nums = [...html.matchAll(/href=["']\/blocks\/(\d+)["']/g)].map((m) => Number(m[1]));
        const h = nums.length ? Math.max(...nums) : null;
        if (h) netCache = { height: h, at: Date.now() };
        resolve(h || netCache.height);
      });
    });
    req.on('timeout', () => req.destroy(new Error('timeout')));
    req.on('error', () => resolve(netCache.height));
  });
}

async function status() {
  const auth = zalletEnv.ZALLET_RPC_USER ? `${zalletEnv.ZALLET_RPC_USER}:${zalletEnv.ZALLET_RPC_PASSWORD}` : null;
  const zurl = zalletEnv.ZALLET_RPC_URL || 'http://127.0.0.1:28232';
  const [net, chain, peers, wstat, accounts] = await Promise.all([
    networkHeight(),
    rpc(ZEBRA_URL, 'getblockchaininfo'),
    rpc(ZEBRA_URL, 'getpeerinfo'),
    rpc(zurl, 'getwalletstatus', [], auth),
    rpc(zurl, 'z_listaccounts', [], auth),
  ]);
  const acc = accounts.result && accounts.result[0];
  const address = acc && acc.addresses && acc.addresses.length ? acc.addresses[acc.addresses.length - 1].ua : null;
  const balance = acc ? await rpc(zurl, 'z_getbalanceforaccount', [acc.account_uuid], auth) : null;
  const peerList = Array.isArray(peers.result) ? peers.result : [];
  return {
    time: new Date().toISOString(),
    network: { height: net, source: EXPLORER },
    node: chain.error
      ? { online: false, error: chain.error.message }
      : {
          online: true,
          height: chain.result.blocks,
          estimatedHeight: chain.result.estimatedheight,
          peers: peerList.length,
          version: (peerList[0] && peerList[0].subver) || null,
        },
    wallet: wstat.error
      ? { online: false, error: wstat.error.message }
      : {
          online: true,
          nodeTip: wstat.result.node_tip && wstat.result.node_tip.height,
          walletTip: wstat.result.wallet_tip && wstat.result.wallet_tip.height,
          locked: wstat.result.locked,
          balance: balance && balance.result !== undefined ? balance.result : null,
          balanceError: balance && balance.error ? balance.error.message : null,
        },
    account: acc ? { name: acc.name, uuid: acc.account_uuid, address } : null,
  };
}

const page = path.join(__dirname, 'index.html');
http
  .createServer(async (req, res) => {
    if (req.url.startsWith('/api/status')) {
      const s = await status();
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
      return res.end(JSON.stringify(s));
    }
    // Тестовый перевод: прокси к Java-бэкенду (/api/dev/wallet работает только в режиме mock).
    if (req.url.startsWith('/api/backend/wallet')) {
      const target = BACKEND + '/api/dev/wallet' + req.url.slice('/api/backend/wallet'.length);
      const chunks = [];
      req.on('data', (c) => chunks.push(c));
      req.on('end', () => {
        const up = http.request(target, { method: req.method, headers: { 'Content-Type': 'application/json' }, timeout: 15000 }, (r) => {
          res.writeHead(r.statusCode, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
          r.pipe(res);
        });
        up.on('timeout', () => up.destroy(new Error('timeout')));
        up.on('error', (e) => {
          res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ error: 'backend недоступен (' + e.code + '). Запустите: ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev', offline: true }));
        });
        up.end(Buffer.concat(chunks));
      });
      return;
    }
    if (req.url === '/' || req.url.startsWith('/index.html')) {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      return fs.createReadStream(page).pipe(res);
    }
    res.writeHead(404).end('not found');
  })
  .listen(PORT, '127.0.0.1', () => console.log(`Dashboard: http://127.0.0.1:${PORT}`));
