---
title: Server settings
keywords: [config toml, serverconfig, party size, simulation distance]
---
Edit `config/storynpcs-server.toml`. A file at `<world>/serverconfig/storynpcs-server.toml` wins for that world. The server sends these settings to players, so put no secrets in it. Lite uses [its own file](lite.md#settings-and-permissions).

Or change them in the game as an admin:

- `/storynpcs config get guide.arrows` shows a setting.
- `/storynpcs config set guide.arrows false` changes it.
- `/storynpcs config reset guide.arrows` brings the default back.

In older worlds `storynpcs/admin/runtime_tunables.json` can still replace a distance. The log says so at the start.

## On Minecraft 1.20.1

Edit `<world>/serverconfig/storynpcs-server.toml`. For new worlds, put a `storynpcs-server.toml` in `defaultconfigs/`.

{{ settings() }}
