---
title: Quest boards and rankings
keywords: [daily tasks, swap, chest, leaderboard]
---
A Quest Board gives each player their own set of tasks. Finish the set to open the chest. A Ranking Board shows scores.

{{ picture("boards", "A player checks the Quest Board for tasks.", "A player in a green hood reaches for the notices on a wooden board in the square.") }}

## Make a quest board

Run `/storynpcs board new`, name the board and pick its quests. Players can only swap a task if the board has more quests than it hands out. They open it at a Quest Board block or through the dialogue action `OPEN_BOARD`.

**When tasks change:** {{ values("domain/board/BoardReset","BoardReset") }}. The hour and time zone are under [days](settings.md#days).

## Why can't I swap?

- You already started or finished the task.
- You have no swaps left.
- The board has no other quest for you.

## Ranking boards

Pick what to count. A faction score needs a faction, a scoreboard score needs an objective. With the right to manage players, `/storynpcs ranking show quests` shows the quest ranking and `/storynpcs ranking refresh` counts again.

{{ values("domain/ranking/RankingBy","RankingBy") }}
