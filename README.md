# Undying World: custom server plugins

Three custom Paper plugins I built for **Undying World**, a Minecraft survival server that a 14-person volunteer team took from backlog to public release. Since launch the server has held a stable 50+ players online.

I wrote these plugins with **Claude Code**: I defined what each feature had to do, worked through it with Claude Code, and checked the result in-game before it went live for players.

| Plugin | What it does | Stack |
|---|---|---|
| [UndyingFeatures](UndyingFeatures) | 10 player features in one modular plugin: player scale, personal dynamic lighting, extended view radius, nickname styles, NPC chunk-loaders (Citizens), Architect's multi-tool (WorldEdit/WorldGuard), particle "spit", item rename and lore editing with MiniMessage colours, and a coins and gems scoreboard (TAB, PlaceholderAPI); each feature has its own permission | Java 21, Paper API, SQLite (HikariCP), Maven |
| [UndyingInspection](UndyingInspection) | Runs the "build tour" community event: players submit their builds, a host visits them in order with a boss-bar progress tracker, moderators pick the winners in a GUI, and winners claim configurable rewards | Java 21, Paper API, SQLite, Vault, Maven |
| [UndyingParticles](UndyingParticles) | Cosmetic particle effects: players pick particles and shapes in a GUI, with access unlocked by rank | Java 21, Paper API, Maven |

## What this shows

- **Modular structure:** UndyingFeatures keeps every feature in its own module with its own command and permission, so features can be switched on and off independently.
- **Configurable by non-developers:** messages, menus, rewards and limits live in YAML configs, so moderators can change them without touching code.
- **Working with AI, with review:** Claude Code wrote the code; I owned the scope and checked every feature before release.

## Notes

- Player-facing text and configs are in Russian, because the server's audience is Russian-speaking.
- This is a showcase copy without the original commit history. The originals live in the team's private repositories and were committed from a shared team account.
- Third-party jars used by UndyingFeatures (TAB, WorldEdit, WorldGuard) are not included. To build it, put them in `UndyingFeatures/libs/`.
