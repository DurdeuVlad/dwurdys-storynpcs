---
title: Server settings
keywords: [config toml, serverconfig, party size, simulation distance]
---
Edit `config/storynpcs-server.toml`. A file at `<world>/serverconfig/storynpcs-server.toml` wins for that world. The server sends these settings to clients. Keep secrets out of the file. [Lite uses YAML](lite.md).

**Minecraft 1.20.1 exception**
Edit `<world>/serverconfig/storynpcs-server.toml` for that world. To seed new worlds put `storynpcs-server.toml` in `defaultconfigs/`. The shared `config/` server path applies to the newer mod lines.

## Change a rule

Run `/storynpcs config get guide.arrows` as an admin. Use `/storynpcs config set guide.arrows false` to disable directions. Check the result with **get**. Use `/storynpcs config reset guide.arrows` to return to the default.

Older worlds can still have overrides in `storynpcs/admin/runtime_tunables.json`. Check the startup log if a distance differs from the file.

{{ settings() }}
