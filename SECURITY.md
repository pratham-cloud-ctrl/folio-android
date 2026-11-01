# Security reporting

Folio is a development preview. The [release gates](docs/RELEASE.md) describe unresolved security and consumer-release work. Reports should identify the affected version or commit and whether the issue also occurs on the latest available preview. No security response SLA or ongoing support commitment for older previews is published.

## Report privately

Do not disclose an exploitable issue or upload a suspicious PDF in a public issue or pull request. If this repository has GitHub private vulnerability reporting enabled, use **Security → Advisories → Report a vulnerability**, or the [private reporting page](https://github.com/pratham-cloud-ctrl/folio-android/security/advisories/new).

If that option is unavailable, open an ordinary issue containing only a request to enable a private reporting channel. Do not include vulnerability details, reproduction files or secrets while a private channel is unavailable. No separate security email is advertised by this project.

Even in a private report, avoid personal, medical, financial or proprietary documents and real document passwords. Prefer a minimal synthetic PDF or a public fixture you may redistribute. If a sensitive file is essential, first describe its structure without attaching it and agree on a safe handling method through the private channel.

## Useful report details

- Affected Folio version/build or commit, Android version and device model; omit serial numbers and other unique identifiers.
- Expected security property, observed behavior and likely impact, such as document access, exported contents, PDF permission handling, temporary-file exposure or denial of service.
- Minimal reproduction steps and a safe generated fixture, including how to create it and any test-only password.
- Relevant sanitized logs and whether the behavior occurs in debug, optimized preview or both.

Folio imports private library copies and may create temporary unlocked rendering snapshots. Cropping, removing annotations and incremental PDF edits do not provide secure redaction or forensic erasure. These documented limits do not replace investigation of behavior that exposes files or violates the stated processing boundaries.
