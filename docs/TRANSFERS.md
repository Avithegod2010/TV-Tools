# Background transfers

TV Tools moves installs, uploads and downloads into one process-scoped coordinator so a
transfer survives leaving a screen, minimising the app, turning the screen off or losing
Wi-Fi for a moment.

## Parts

| Piece | Location | Responsibility |
| --- | --- | --- |
| `TransferCoordinator` | `transfer/TransferCoordinator.kt` | Queue, stage machine, retries, verification, persistence, notification and connection hold |
| `TransferTask` | `transfer/TransferTask.kt` | One unit of work and its persisted fields |
| `TransferStore` | `transfer/TransferStore.kt` | JSON state file for active and interrupted tasks |
| `TransferService` | `transfer/TransferService.kt` | The `dataSync` foreground slot |
| `TransferNotifications` | `transfer/TransferNotifications.kt` | One summary notification with progress and Cancel |
| `InstallSpace`, `InstallFailures` | `transfer/` | Preflight maths and `pm` failure classification |

Screens (`ToolsViewModel`, `FilesViewModel`) only enqueue work and observe `tasks`. They
never own a coroutine that a transfer depends on.

## Stages

`PREPARING` (local copy, stage on the phone) → `SENDING` (upload) → `VERIFYING` (remote size) →
`INSTALLING` (`pm`) → `DONE`. `RECONNECTING` is used between attempts, and `FAILED`,
`CANCELLED` and `INTERRUPTED` are terminal.

## Reliability rules

1. **Local copy first.** A picked URI is copied into app storage before it is queued, so a
   picker permission that expires later cannot break a background transfer.
2. **Staged remote APK.** The APK is uploaded once and reused while its remote size matches.
   The transfer protocol has no checksum or offset, so a partial upload is never resumed.
3. **Verify the outcome, not the reply.** A new install or upgrade needs the published
   version code. A reinstall of the same version needs a changed `lastUpdateTime`, because
   the old copy already reports the same version.
4. **One TV.** A task records the `preferencesHost` it belongs to and refuses to send to a
   different connected TV.
5. **Recovery stays awake, discovery does not.** `ConnectionRecovery` watches while the app
   is visible or a transfer is active; `DeviceDiscovery` still follows the app only.
6. **Process death is visible.** Running tasks are persisted and restored as `INTERRUPTED`
   with one-tap Retry; terminal tasks are never persisted.
7. **Orphans are swept.** `/data/local/tmp/tvtools_install_*` files not referenced by a
   pending task are removed after the first connection of a session.

## Limits

- Retry after a dropped link restarts the upload when the staged copy is gone.
- A restored task needs its staged local file; if Android cleared it the app asks for the
  file again.
- `dataSync` foreground services are capped by Android 15 at about six hours per day.