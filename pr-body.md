**Do not merge yet — awaiting review and device testing, per the task instructions.**

## What changed

**New `transfer` package (process-scoped)**
- `TransferCoordinator` owns the queue, stage state, the data-sync foreground service, the connection hold and the per-TV identity. Screens enqueue work and observe state, so leaving a tab, minimising the app or turning the screen off no longer cancels anything.
- `TransferService` holds one `dataSync` foreground slot with a single summary notification (current file, stage, percent, "N more waiting", one Cancel).
- `TransferStore` persists active and interrupted tasks (JSON, atomic rename, corrupt-file tolerant). On the next launch they return as **Interrupted** with one-tap Retry.
- `TransferTask` models PREPARING → SENDING → VERIFYING → INSTALLING, plus RECONNECTING, DONE, FAILED, CANCELLED, INTERRUPTED.

**Reliability**
- APKs are copied to app storage before queueing, so a picker grant that expires cannot break a background install.
- The remote staged APK is verified by size and reused after a transient failure; the upload is never resumed from an offset the protocol cannot verify.
- Installs verify the outcome against the TV: a new install or upgrade needs the published version, and a **reinstall of the same version needs a changed `lastUpdateTime`**, so a pre-existing copy is never reported as a successful reinstall.
- Retries reconnect only to the task's own TV (`preferencesHost`); a different connected TV is refused rather than receiving data.
- Stage transitions and failures are journaled with the exception chain; no credentials or file contents.
- Starting a transfer holds connection recovery awake; device discovery still follows the app only.

**Wiring**
- `ToolsViewModel` and `FilesViewModel` now delegate to the coordinator and reattach to live progress.
- `ConnectionRecovery` watches when the app is visible **or** a transfer is active.
- Manifest: `FOREGROUND_SERVICE_DATA_SYNC` and the `dataSync` service.

## Tests
- 8 new JVM tests: progress/ETA, package-state classification, install verification (including the reinstall rule), cancellability, store round-trip, terminal pruning, corrupt file, unknown kind.
- `./gradlew :app:testDebugUnitTest` **BUILD SUCCESSFUL** (builder run `48951855070`; the run failed only at artifact upload because the builder's artifact storage quota is currently exhausted).

## Known limitations
- The retry restarts the upload from zero when the staged remote copy is gone; verified resumption is not implemented because the ADB upload command has no checksum/offset support.
- The visible Retry for an interrupted task needs the staged local copy; if Android cleared it, the app asks for the file again.
