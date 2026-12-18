---
name: APK transfer regression coverage
mode: warning
---

If the pull request changes APK transfer behavior involving retries, disconnects,
cancellation, or the app entering the background, look for a relevant regression
test or documented device verification covering the behavior that changed.

When no evidence appears in the changed tests or PR description, report the
specific missing case and point to the changed file. Mark unrelated changes
not applicable. Use only evidence visible in this pull request.
