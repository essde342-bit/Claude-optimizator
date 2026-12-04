# ClaudeOptimizator

A lightweight teleport-request plugin for **Paper 1.21.4** (Java 21).

## Commands

| Command | Description | Permission |
|---|---|---|
| `/s <ник>` | Instantly teleports the named online player to the command sender | Operator by default (`claudeoptimizator.s`) |
| `/tp <ник>` | Sends that player a teleport request | Everyone |
| `/tp accept` | Accepts the pending request | Everyone |
| `/tpc` | Alias-style accept command | Everyone |
| `/tpd` or `/tpdelete` | Rejects the pending request | Everyone |

## Teleport request flow

1. A player uses `/tp <ник>`.
2. The target has **30 seconds** to accept with `/tp accept` or `/tpc`, or reject with `/tpd` or `/tpdelete`.
3. After acceptance, the requesting player must remain in the same position for **5 seconds**.
4. Looking around is allowed. Any positional movement cancels the teleport.
5. If the countdown completes and both players are online, the requester is teleported to the target.

Only one pending request is stored per recipient. A newer request to the same recipient replaces the previous one. Pending requests and warmups are cleaned up when a player leaves or the plugin disables.

## Build

Requirements: JDK 21 and Maven.

```bash
mvn clean package
```

The plugin JAR will be created in `target/claude-optimizator-1.0.0.jar`. Put it in the server's `plugins` directory and restart Paper 1.21.4.

## Permissions

- `claudeoptimizator.s` — use `/s`; defaults to operators.
