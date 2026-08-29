const express = require('express');
const crypto = require('crypto');
const { Client } = require('ssh2');

const app = express();
const PORT = process.env.PORT || 8080;

// Server config — prefer env; hardcoded values are last-resort fallbacks for local dev
const SERVER_PUBLIC_KEY = process.env.SERVER_PUBLIC_KEY || 'G1ReQCSgRG/MdfF5/SMrcnU+lKQMlwkr9aIA7/ZK5WI=';
const SERVER_ENDPOINT = process.env.SERVER_ENDPOINT || '35.206.67.49:51820';
const VPN_SUBNET = '10.66.66';
const DNS_SERVERS = '1.1.1.1, 1.0.0.1';

// SSH config for WireGuard server — set as Cloud Run env vars
const WG_SSH_HOST = process.env.WG_SSH_HOST || '35.206.67.49';
const WG_SSH_PORT = parseInt(process.env.WG_SSH_PORT || '22', 10);
const WG_SSH_USER = process.env.WG_SSH_USER || 'root';
const WG_SSH_KEY = process.env.WG_SSH_KEY || ''; // base64-encoded private key
const WG_INTERFACE = process.env.WG_INTERFACE || 'wg0';

// API authentication — required for all /api/peers* routes
const API_KEY = process.env.API_KEY || '';

app.use(express.json({ limit: '32kb' }));

// In-memory peer store (Cloud Run is ephemeral; sync from wg show on boot when SSH works)
const peers = new Map();
let nextIP = 2; // .1 is the server

// Simple rate limit: max registrations per IP per window
const rateBuckets = new Map();
const RATE_LIMIT = 10;
const RATE_WINDOW_MS = 60_000;

// WireGuard Curve25519 public keys are 32 bytes → 44-char base64 with padding
const WG_KEY_RE = /^[A-Za-z0-9+/]{42,44}={0,2}$/;

function isValidWgKey(key) {
  if (typeof key !== 'string' || !WG_KEY_RE.test(key)) return false;
  try {
    return Buffer.from(key, 'base64').length === 32;
  } catch {
    return false;
  }
}

function isValidAssignedIp(ipCidr) {
  // Expect 10.66.66.N/32
  return typeof ipCidr === 'string' && /^10\.66\.66\.(?:[2-9]|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-4])\/32$/.test(ipCidr);
}

function clientIp(req) {
  const fwd = req.headers['x-forwarded-for'];
  if (typeof fwd === 'string' && fwd.length) return fwd.split(',')[0].trim();
  return req.socket?.remoteAddress || 'unknown';
}

function checkRateLimit(ip) {
  const now = Date.now();
  let bucket = rateBuckets.get(ip);
  if (!bucket || now - bucket.start > RATE_WINDOW_MS) {
    bucket = { start: now, count: 0 };
    rateBuckets.set(ip, bucket);
  }
  bucket.count += 1;
  return bucket.count <= RATE_LIMIT;
}

// ---------------------------------------------------------------------------
// Auth middleware — Bearer token or X-API-Key
// ---------------------------------------------------------------------------
function requireAuth(req, res, next) {
  if (!API_KEY) {
    console.error('API_KEY is not configured — refusing peer operations');
    return res.status(503).json({ error: 'API authentication not configured' });
  }

  const header = req.headers.authorization || '';
  const bearer = header.startsWith('Bearer ') ? header.slice(7).trim() : '';
  const xKey = (req.headers['x-api-key'] || '').toString().trim();
  const provided = bearer || xKey;

  if (!provided || provided.length !== API_KEY.length) {
    return res.status(401).json({ error: 'Unauthorized' });
  }

  // Constant-time compare
  const a = Buffer.from(provided);
  const b = Buffer.from(API_KEY);
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
    return res.status(401).json({ error: 'Unauthorized' });
  }

  return next();
}

// ---------------------------------------------------------------------------
// SSH helper — execute a command on the WireGuard server
// ---------------------------------------------------------------------------
function sshExec(command, stdinData = null) {
  return new Promise((resolve, reject) => {
    if (!WG_SSH_KEY) {
      return reject(new Error('WG_SSH_KEY not configured — skipping SSH'));
    }

    const conn = new Client();
    let output = '';
    let errorOutput = '';

    conn.on('ready', () => {
      conn.exec(command, (err, stream) => {
        if (err) {
          conn.end();
          return reject(err);
        }

        if (stdinData != null) {
          stream.stdin.write(stdinData);
          stream.stdin.end();
        }

        stream.on('data', (data) => { output += data.toString(); });
        stream.stderr.on('data', (data) => { errorOutput += data.toString(); });

        stream.on('close', (code) => {
          conn.end();
          if (code === 0) {
            resolve(output.trim());
          } else {
            reject(new Error(`SSH command failed (exit ${code}): ${errorOutput || output}`));
          }
        });
      });
    });

    conn.on('error', (err) => reject(err));

    let privateKey;
    try {
      privateKey = Buffer.from(WG_SSH_KEY, 'base64').toString('utf-8');
    } catch (e) {
      return reject(new Error('Failed to decode WG_SSH_KEY from base64'));
    }

    conn.connect({
      host: WG_SSH_HOST,
      port: WG_SSH_PORT,
      username: WG_SSH_USER,
      privateKey,
      readyTimeout: 10000,
    });
  });
}

// ---------------------------------------------------------------------------
// Apply a peer via SSH without shell-interpolating untrusted key material
// Keys are validated then written via base64 pipes (stdin → remote files).
// ---------------------------------------------------------------------------
async function applyPeerToServer(publicKey, presharedKey, assignedIP) {
  if (!isValidWgKey(publicKey) || !isValidWgKey(presharedKey) || !isValidAssignedIp(assignedIP)) {
    return { success: false, error: 'Invalid peer parameters' };
  }

  try {
    const token = crypto.randomBytes(8).toString('hex');
    const pskFile = `/tmp/psk_${token}`;
    const pubFile = `/tmp/pub_${token}`;

    // Stage public key and PSK as files (content via stdin, not argv)
    await sshExec(`cat > ${pskFile}`, `${presharedKey}\n`);
    await sshExec(`cat > ${pubFile}`, `${publicKey}\n`);

    // Read keys from files into wg set — public key from file via command substitution of validated path only
    // Paths use only hex token (safe). Interface name is from trusted env.
    const iface = WG_INTERFACE.replace(/[^a-zA-Z0-9]/g, '');
    await sshExec(
      `sudo wg set ${iface} peer "$(tr -d '\\n' < ${pubFile})" preshared-key ${pskFile} allowed-ips ${assignedIP} && rm -f ${pskFile} ${pubFile}`
    );

    console.log(`Peer ${publicKey.substring(0, 8)}... applied to ${iface}`);

    await sshExec([
      'sudo sysctl -q -w net.ipv4.ip_forward=1',
      `sudo iptables -t nat -C POSTROUTING -s ${VPN_SUBNET}.0/24 -o ens4 -j MASQUERADE 2>/dev/null || sudo iptables -t nat -A POSTROUTING -s ${VPN_SUBNET}.0/24 -o ens4 -j MASQUERADE`,
    ].join(' && '));

    return { success: true };
  } catch (err) {
    console.error(`SSH apply failed: ${err.message}`);
    return { success: false, error: err.message };
  }
}

async function removePeerFromServer(publicKey) {
  if (!isValidWgKey(publicKey)) {
    return { success: false, error: 'Invalid public key' };
  }

  try {
    const token = crypto.randomBytes(8).toString('hex');
    const pubFile = `/tmp/pub_rm_${token}`;
    await sshExec(`cat > ${pubFile}`, `${publicKey}\n`);
    const iface = WG_INTERFACE.replace(/[^a-zA-Z0-9]/g, '');
    await sshExec(
      `sudo wg set ${iface} peer "$(tr -d '\\n' < ${pubFile})" remove && rm -f ${pubFile}`
    );
    console.log(`Peer ${publicKey.substring(0, 8)}... removed from ${iface}`);
    return { success: true };
  } catch (err) {
    console.error(`SSH remove failed: ${err.message}`);
    return { success: false, error: err.message };
  }
}

// ---------------------------------------------------------------------------
// Boot: optional sync of nextIP / peer keys from live wg show
// ---------------------------------------------------------------------------
async function syncFromWireGuard() {
  if (!WG_SSH_KEY) {
    console.log('SSH not configured — skip peer sync');
    return;
  }
  try {
    const out = await sshExec(`sudo wg show ${WG_INTERFACE.replace(/[^a-zA-Z0-9]/g, '')} dump`);
    // dump: first line server, then peers: public_key psk endpoint allowed_ips ...
    const lines = out.split('\n').slice(1).filter(Boolean);
    let maxHost = 1;
    for (const line of lines) {
      const parts = line.split('\t');
      const pub = parts[0];
      const allowed = parts[3] || '';
      if (!isValidWgKey(pub)) continue;
      const m = allowed.match(/10\.66\.66\.(\d+)/);
      if (m) {
        const host = parseInt(m[1], 10);
        if (host > maxHost) maxHost = host;
      }
      if (!peers.has(pub)) {
        peers.set(pub, {
          name: `synced-${pub.substring(0, 8)}`,
          publicKey: pub,
          assignedIP: allowed.includes('/32') ? allowed.split(',')[0] : `${allowed}/32`,
          presharedKey: null,
          createdAt: new Date().toISOString(),
          synced: true,
        });
      }
    }
    nextIP = Math.max(nextIP, maxHost + 1);
    console.log(`Synced ${lines.length} peers from WireGuard; nextIP=${nextIP}`);
  } catch (err) {
    console.warn(`Peer sync failed: ${err.message}`);
  }
}

// ---------------------------------------------------------------------------
// Health check — Cloud Run readiness probe (no secrets)
// ---------------------------------------------------------------------------
app.get('/api/health', (_req, res) => {
  res.status(200).json({
    status: 'ok',
    service: 'sovereign-vpn-control-plane',
    activePeers: peers.size,
    sshConfigured: !!WG_SSH_KEY,
    authConfigured: !!API_KEY,
    timestamp: new Date().toISOString(),
  });
});


// ---------------------------------------------------------------------------
// Authentication Middleware — applied to all /api/peers routes
// ---------------------------------------------------------------------------
function requireAuth(req, res, next) {
  const adminApiKey = process.env.ADMIN_API_KEY;

  if (!adminApiKey) {
    console.error('CRITICAL: ADMIN_API_KEY is not set. Failing closed.');
    return res.status(500).json({ error: 'Server configuration error' });
  }

  const providedKey = req.headers['x-api-key'];

  if (!providedKey || typeof providedKey !== 'string') {
    return res.status(401).json({ error: 'Unauthorized: Missing or invalid API key' });
  }

  const providedBuffer = Buffer.from(providedKey, 'utf-8');
  const expectedBuffer = Buffer.from(adminApiKey, 'utf-8');

  if (providedBuffer.length !== expectedBuffer.length || !crypto.timingSafeEqual(providedBuffer, expectedBuffer)) {
    return res.status(403).json({ error: 'Forbidden: Invalid API key' });
  }

  next();
}

app.use('/api/peers', requireAuth);

// ---------------------------------------------------------------------------
// POST /api/peers — Zero-Trust peer provisioning (auth required)
// ---------------------------------------------------------------------------
app.post('/api/peers', requireAuth, async (req, res) => {
  try {
    const ip = clientIp(req);
    if (!checkRateLimit(ip)) {
      return res.status(429).json({ error: 'Rate limit exceeded' });
    }

    const { name, publicKey } = req.body || {};

    if (!name || typeof name !== 'string' || name.trim().length === 0 || name.trim().length > 64) {
      return res.status(400).json({ error: 'Peer name is required (1–64 chars)' });
    }

    if (!isValidWgKey(publicKey)) {
      return res.status(400).json({
        error: 'Invalid public key: must be 32-byte Curve25519 base64',
      });
    }

    if (peers.has(publicKey)) {
      return res.status(409).json({ error: 'Peer with this public key already exists' });
    }

    if (nextIP > 254) {
      return res.status(507).json({ error: 'VPN subnet exhausted' });
    }

    const clientIP = `${VPN_SUBNET}.${nextIP}`;
    nextIP += 1;

    const presharedKey = crypto.randomBytes(32).toString('base64');

    const peer = {
      name: name.trim().replace(/[^\w\s.\-@]/g, ''),
      publicKey,
      assignedIP: `${clientIP}/32`,
      presharedKey,
      createdAt: new Date().toISOString(),
    };
    peers.set(publicKey, peer);

    const sshResult = await applyPeerToServer(publicKey, presharedKey, `${clientIP}/32`);

    res.status(201).json({
      message: `Peer "${peer.name}" registered`,
      peer: {
        name: peer.name,
        assignedIP: `${clientIP}/32`,
        createdAt: peer.createdAt,
      },
      serverConfig: {
        serverPublicKey: SERVER_PUBLIC_KEY,
        endpoint: SERVER_ENDPOINT,
        presharedKey,
        dns: DNS_SERVERS,
        allowedIPs: '0.0.0.0/0, ::/0',
        persistentKeepalive: 25,
      },
      // Avoid multiline peer blocks in JSON (some mobile parsers choke)
      serverPeerBlock: `[Peer] # ${peer.name} PublicKey=${publicKey} AllowedIPs=${clientIP}/32`,
      serverApplied: sshResult.success,
    });
  } catch (err) {
    console.error('Peer registration error:', err);
    res.status(500).json({ error: 'Failed to register peer', details: err.message });
  }
});

// ---------------------------------------------------------------------------
// GET /api/peers — List peers (auth required, no secrets)
// ---------------------------------------------------------------------------
app.get('/api/peers', requireAuth, (_req, res) => {
  const peerList = Array.from(peers.values()).map(({ name, publicKey, assignedIP, createdAt }) => ({
    name,
    publicKey,
    assignedIP,
    createdAt,
  }));

  res.status(200).json({ count: peerList.length, peers: peerList });
});

// ---------------------------------------------------------------------------
// DELETE /api/peers/:publicKey — Revoke a peer (auth required)
// ---------------------------------------------------------------------------
app.delete('/api/peers/:publicKey', requireAuth, async (req, res) => {
  const decoded = decodeURIComponent(req.params.publicKey);

  if (!isValidWgKey(decoded)) {
    return res.status(400).json({ error: 'Invalid public key' });
  }

  if (!peers.has(decoded)) {
    // Still attempt WG remove for orphan cleanup
    const sshResult = await removePeerFromServer(decoded);
    if (sshResult.success) {
      return res.status(200).json({
        message: 'Peer removed from WireGuard (was not in memory store)',
        serverRemoved: true,
      });
    }
    return res.status(404).json({ error: 'Peer not found' });
  }

  const peer = peers.get(decoded);
  peers.delete(decoded);

  const sshResult = await removePeerFromServer(decoded);

  res.status(200).json({
    message: `Peer "${peer.name}" revoked`,
    removedPeer: {
      name: peer.name,
      publicKey: decoded,
      assignedIP: peer.assignedIP,
    },
    serverRemoved: sshResult.success,
  });
});

app.listen(PORT, () => {
  console.log(`Control Plane API listening on port ${PORT}`);
  console.log(`Zero-Trust mode: clients generate their own keys`);
  console.log(`Auth: ${API_KEY ? 'ENABLED' : 'DISABLED (set API_KEY)'}`);
  console.log(`SSH auto-apply: ${WG_SSH_KEY ? 'ENABLED' : 'DISABLED (set WG_SSH_KEY)'}`);
  syncFromWireGuard().catch((e) => console.warn(e.message));
});
