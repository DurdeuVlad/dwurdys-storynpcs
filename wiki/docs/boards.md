---
title: Quest boards and rankings
keywords: [daily tasks, swap, chest, leaderboard]
---
Use a Quest Board for a personal set of tasks. Check the goals and swap cost before starting a task. Finish the set to open the chest. A Ranking Board shows scores instead.

{{ picture("boards", "A player checks the Quest Board for tasks.", "A player in a green hood reaches for the notices on a wooden board in the square.") }}

## Make a quest board

Run `/storynpcs board new`. Name the board, save it and inspect its templates. Each player draws tasks from eligible templates. Include spare templates if you want players to swap. Give players access through a Quest Board block or the `OPEN_BOARD` dialogue action.

Reset modes include {{ values("domain/board/BoardReset","BoardReset") }}. Check the [server clock](settings.md#days) when tasks change at the wrong time.

## Why can't I swap?

You cannot swap a task you have started or finished. Check how many swaps remain. If the board cannot draw another eligible task, the swap fails even with swaps left.

## Ranking boards

Pick what to count. Faction scores need a faction and scoreboard scores need an objective. Use `/storynpcs ranking show quests` with player management access to check quest standings. Use `/storynpcs ranking refresh` to refresh the list.

{{ values("domain/ranking/RankingBy","RankingBy") }}
