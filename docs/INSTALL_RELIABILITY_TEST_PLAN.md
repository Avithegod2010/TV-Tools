# APK install reliability checks

Use disposable, known-good test APKs on devices you own. Do not clear TV Tools
data or delete existing transfer queues to make an upgrade test pass.

## User reports and scope

- Large APK failures and progress reports motivate the real-TV check in
  [#11](https://github.com/Avithegod2010/TV-Tools/issues/11#issuecomment-7282573133).
- Reconnect loops motivate the retry check. Retry can reuse a *complete* upload;
  a partial upload is not resumable. Disconnecting the TV is a separate test
  from briefly putting the phone app in the background.
- Sort order in the phone's Android APK picker and sort order in the in-app TV
  Files screen are separate settings. A custom APK picker is outside this patch.

## Check on the current stable release, then repeat on the candidate

1. On the Jio box, use the same known-good large standalone APK (roughly 180 MB).
   Install with TV Tools open. Record phone/TV OS, TV model, TV Tools build,
   transfer phase, and whether the installed package and incoming version match.
2. Start the same install again and press Home during transfer. Return to the
   app, record what it reports, then check the installed version on the TV. A
   same-version reinstall needs evidence that the update time changed; seeing
   a previously installed app does not prove that this attempt succeeded.
3. In a separate run, interrupt the connection after upload completes but
   before installation is confirmed. Reconnect and Retry. Check that a complete
   staged APK is reused, the TV reports the expected version, and diagnostics
   show whether the package manager was called again. Use a separate, supported split bundle to test both
   staging formats. An interrupted partial upload must not be mistaken for a
   complete one.
4. Repeat for an ambiguous outcome where device information is unavailable.
   Record what the UI says without assuming the app was or was not installed.
   The UI must not report success based only on a package that was already there.

Real-device results are separate from JVM tests and phone-emulator CI. Do not
claim Jio compatibility for this patch until these results are recorded.
