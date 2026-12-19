# Zcash testnet: Zebra node + Zallet wallet (Docker)

Testnet only. TAZ coins have no value.

| Container | Image | Host port | Purpose |
|---|---|---|---|
| `zebra-testnet` | `zfnd/zebra:latest` (8.0.1) | `127.0.0.1:18232` (JSON-RPC, no auth) | Full node, syncs the chain |
| `zallet` | `zodlinc/zallet:latest` (0.1.0-beta.5) | `127.0.0.1:28232` (JSON-RPC, basic auth) | Terminal hot wallet, the Java backend calls it |
| `terminal-postgres` | `postgres:16` | `127.0.0.1:5433` (db/user/password `terminal`) | Backend database, `docker compose -f docker-compose.yml up -d` |

Both run in the Docker network `zcash`. Volumes: `zebra-testnet-cache` (chain, ~27 GB when synced), `zallet-data` (wallet).

## Start from scratch

```powershell
docker network create zcash

docker run -d --name zebra-testnet --network zcash --restart unless-stopped `
  -p 127.0.0.1:18232:18232 `
  -e ZEBRA_NETWORK__NETWORK=Testnet `
  -e ZEBRA_RPC__LISTEN_ADDR=0.0.0.0:18232 `
  -e ZEBRA_RPC__INDEXER_LISTEN_ADDR=0.0.0.0:8230 `
  -e ZEBRA_RPC__ENABLE_COOKIE_AUTH=false `
  -v zebra-testnet-cache:/home/zebra/.cache/zebra zfnd/zebra:latest

# Zallet runs as Zebra's UID (10001): it reads Zebra's state files directly, some are mode 600.
docker volume create zallet-data
# cp zallet/zallet.toml.example zallet/zallet.toml, set the password, copy it into the volume, then:
docker run --rm --user 0:0 --entrypoint sh -v zallet-data:/var/lib/zallet zfnd/zebra:latest -c "chown -R 10001:10001 /var/lib/zallet"
docker run --rm --user 10001:10001 -v zallet-data:/var/lib/zallet zodlinc/zallet:latest --datadir /var/lib/zallet generate-encryption-identity
docker run --rm --user 10001:10001 -v zallet-data:/var/lib/zallet zodlinc/zallet:latest --datadir /var/lib/zallet init-wallet-encryption
docker run --rm --user 10001:10001 -v zallet-data:/var/lib/zallet zodlinc/zallet:latest --datadir /var/lib/zallet generate-mnemonic

docker run -d --name zallet --user 10001:10001 --network zcash --restart unless-stopped `
  --tmpfs /tmp:rw,mode=1777 -p 127.0.0.1:28232:28232 `
  -v zallet-data:/var/lib/zallet -v zebra-testnet-cache:/zebra-state:ro `
  zodlinc/zallet:latest --datadir /var/lib/zallet start
```

RPC credentials for the backend: `zallet/rpc.env` (copy from `rpc.env.example`; git-ignored).

## Check status

```powershell
docker logs --tail 5 zebra-testnet
docker logs --tail 5 zallet
```

Zallet RPC `getwalletstatus` returns `node_tip` and `wallet_tip`. Balance and spend calls return error `-10` until the wallet has caught up with the chain tip.

## RPC notes (Zallet 0.1.0-beta.5, checked)

- `z_getnewaccount ["terminal"]` creates an account; `z_getaddressforaccount [uuid]` returns a unified `utest1…` address (Orchard + Sapling + transparent).
- `validateaddress` works; `z_validateaddress` does not exist.
- `z_gettotalbalance`, `z_getbalanceforaccount` exist; they work once synced.
- `z_getoperationstatus` exists, takes a list of operation ids.
- `z_sendmany`: `fee` must be `null` (ZIP 317 fees).
