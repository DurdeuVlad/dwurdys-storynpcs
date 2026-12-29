---
title: Permissions
keywords: [operator level, LuckPerms, permission nodes, admin]
---
Without a permission provider, operator level 2 has all creator rights. With a provider, check the actual nodes. Grant `storynpcs.dialogues` for conversations and `storynpcs.quests` for quest editing. Add `storynpcs.npcs` if the author needs to change the character itself.

## Creator rights

{{ rights() }}

## Check access

Test with a separate non-operator account. Check that the intended editor opens and that `/storynpcs config` stays restricted. Keep admin access limited to trusted operators. Commands embedded in content can affect other players.
