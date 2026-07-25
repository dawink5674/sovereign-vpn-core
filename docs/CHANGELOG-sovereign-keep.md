# Sovereign Keep VPN — v1.1.0

**Package:** `com.sovereign.dragonscale`  
**Version code:** 2  
**Date:** 2026-07-25

## Highlights

### Security
- Control plane requires API key (`Authorization: Bearer` / `X-API-Key`) on all `/api/peers*` routes
- Command-injection hardening: WireGuard keys validated and staged via SSH stdin files (no shell interpolation of untrusted material)
- Rate limiting on peer registration
- Android never accepts a server-supplied private key (true zero-trust client keys)
- Release APK embeds API key from local `local.properties` (not committed)

### GCP / VPN ops
- Redeployed Cloud Run revision with auth + SSH peer apply
- Pruned all stale/orphan WireGuard peers (clean `wg0`)
- Added 2 GiB swap on free-tier `e2-micro`
- Confirmed IP forwarding + NAT masquerade healthy

### VPN capabilities
- Full-tunnel AllowedIPs (`0.0.0.0/0` + `::/0`)
- Dual DNS (1.1.1.1 / 1.0.0.1)
- Credential rotation API on `VpnManager.rotateAndReregister`

### UI — Sovereign Keep (medieval castle defense)
- Rebrand display name to **Sovereign Keep**
- Forge gold / banner crimson / night stone palette
- Keep Gate controls: Swear Fealty, Lower/Raise Drawbridge
- Battlement Status, Scribe’s Log, **global Realm Map** (equirectangular world + secure path)

## Install

Sideload the APK (debug-signed release for personal use). First launch → **Swear Fealty** → **Lower Drawbridge**.

## Control plane

- Health (public): `GET /api/health`
- Peers (auth required): `GET|POST|DELETE /api/peers*`
