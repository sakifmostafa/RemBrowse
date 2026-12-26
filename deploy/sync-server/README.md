# RemBrowse sync server

Keeps your bookmarks, reading list, history and saved passwords the same on your phone and laptop,
lets each show the tabs open on the other, and sends pages between them. You run it yourself;
RemBrowse has no server of its own for this, and sync is off until you turn it on in
**Settings → Sync**.

It is one small file for Node.js 22 with nothing to install, and stores a few files on disk.

## What it can see

Everything is encrypted on your devices with a secret the server never gets. The server sees
random names, sizes, times, which kinds of things each device syncs and your devices' IP addresses,
not your bookmarks, history, passwords, tabs or device names. It could withhold or delete what it
holds, or hand out an older copy. Your devices each keep everything they sync, so the server needs
no backup.

## Start it

You need Docker with Compose, on a computer that is always on.

```bash
cd deploy/sync-server
echo "SYNC_KEY=$(openssl rand -hex 24)" > .env && chmod 600 .env
docker compose up -d
```

Without Docker: `SYNC_KEY=… DATA_DIR=./data PORT=8475 node server.mjs`.

It answers on `127.0.0.1:8475`, this computer only. Then give your devices a way to it, one of:

* **Tailscale or another VPN** (simplest, and nothing is open to the internet):
  `tailscale serve --bg 8475`, then use `https://<computer>.<tailnet>.ts.net`.
* **Your own domain**: a reverse proxy such as Caddy
  (`sync.example.com { reverse_proxy 127.0.0.1:8475 }`) or a Cloudflare Tunnel to
  `http://127.0.0.1:8475`. Let requests wait at least 60 seconds, and
  limit requests and connections per address if your proxy can.
* **Home network only**: add `SYNC_BIND=0.0.0.0` to `.env`, run `docker compose up -d` again, and
  use `http://<computer's address>:8475`. RemBrowse takes `http://` only for addresses of a
  private network. The server's key then travels unencrypted, on any network the device is in: on
  another Wi-Fi, whatever has the same address there gets it too. Whoever has the key can delete
  or fill what the server holds, but not read it. For a device you take along, choose one of the
  other two ways.

## Connect your devices

1. On the first device: **Settings → Sync → First device**. Type the address and the `SYNC_KEY`
   from `.env`.
2. There, choose **Add a device**. It shows a code that works once, for ten minutes.
3. On the other device: **Settings → Sync → Add this device**. Type the address and the code.

## A lost device

Removing a device in Settings only takes it off the list: it still knows the key and the secret.
To lock it out, turn sync off on your other devices, put a new `SYNC_KEY` in `.env`, run
`docker compose up -d`, and set sync up again. What you have stays on the devices.

If your passwords were synced, change the important ones: whoever can get into the device may have
them all.

## Tests

`node --test server.test.mjs`
