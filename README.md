# MineZero Fabric 1.21.1 — Alpha 0.2

## Changes in this build
- Checkpoints are stored in the world's Overworld saved-data file using Minecraft PersistentState.
- Checkpoints survive player disconnects and normal world/server restarts after the world is saved.
- `/minezero checkpoint` saves the player's dimension, position and rotation.
- `/minezero restore` returns the player to the saved location.
- The saved location is also used after player respawn.

## Still not implemented
- Inventory, health, hunger, XP and status-effect snapshots.
- Block and block-entity diffs, entity snapshots, weather/time restore.
- Artifact Flute, keybinds, gamerules, config and original Forge features.

## Build
Use the GitHub Actions workflow `Build MineZero Fabric 1.21.1`. A successful run uploads the mod JAR as an artifact. Requires Minecraft 1.21.1, Fabric Loader and Fabric API.

This is an incremental port, not a complete recreation of the original Forge/NeoForge mod. Test on a copy of your world and keep backups.