# Clanopoly for RuneLite

Clanopoly runs clan board events. Your team rolls, completes the current task,
and earns points. The RuneLite sidebar shows your objective, teams, standings,
and recent drops.

## Join an event

1. In Discord, click **Join Clanopoly** on the event card and enter your RuneScape name.
2. Once the host assigns you, open the Clanopoly sidebar and click **Connect Discord**.
3. Approve the connection in your browser and return to RuneLite. Use **Teams** to confirm your name and assignment.
4. Keep **Loot Tracker** enabled. Use **Open board** for the full board and **How to play** for the rules.

[Clanopoly player, host, and tracking guide](https://clanopoly-api.onrender.com/guide)

## Tracking and data

Tracking is opt-in. The plugin sends your RuneScape name and event
activity to the configured Clanopoly service. Reports can include XP gains,
loot item names, IDs and quantities, recognized raid rewards, and matching pet drops.
The service associates these with the team and displays relevant receipts and
scores to event participants. Pet notifications are parsed locally.
The plugin does not send raw chat, Discord credentials, or RuneScape credentials.

The Discord connection uses the **identify** scope to look up your assignments.
Clanopoly stores a hashed connection credential and Discord user ID on the service.
RuneLite stores the Clanopoly session credential locally. Use **Disconnect Discord**
in the sidebar to remove that connection, or turn off the plugin to stop tracking.
With manual tracking, turn off **Enable event tracking** in settings.

## Development

This repository contains the RuneLite plugin. Use JDK 21 to run the development
launcher. On Windows run `gradlew.bat runDev` from the repository root. On
macOS or Linux run `./gradlew runDev`.

Clanopoly is an independent fan project by Spocktuah and Spockdevelopment.
Old School RuneScape game assets belong to Jagex Ltd. The plugin loads matching
game icons through RuneLite.
