# Contributing

Thanks for helping improve the CMF Watch Companion. Contributions to the Android app, BLE protocol documentation, tests, and examples are welcome.

All participants are expected to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Before opening an issue or pull request

- Search existing issues and pull requests for related work.
- Use the issue forms for bug reports, feature requests, and protocol or compatibility reports.
- For larger changes, open an issue first to agree on scope and approach.
- Community pull requests must target `companion-overhaul`, not `main`. The `main` branch is reserved for releases; only maintainers may open a promotion pull request from this repository's `companion-overhaul` branch.
- Keep pull requests focused and describe what changed, why, and how it was tested.

## Development setup

### Android companion app

Requires JDK 17 or newer and the Android SDK configured for this project. CI currently uses JDK 21.

```bash
cd android
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
./gradlew assembleRelease
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`.

The GitHub Actions CI workflow runs Android unit tests, lint, and a release build for pull requests and pushes to `main` and `companion-overhaul`. The separate [Python client repository](https://github.com/ArunaK-netizen/cmf_watch_python_client) has its own setup and contribution instructions.

## Release signing

The release workflow requires the persistent signing key configured as the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` GitHub Actions secrets. It will not publish an APK signed with a temporary key, because that would prevent reliable in-place updates. Never commit a keystore or its passwords.

## Privacy and security

- Never include real health, biometric, GPS/location, or personal telemetry data in issues, pull requests, tests, or screenshots.
- Never publish watch MAC addresses, pairing keys, credentials, or other authentication secrets.
- Do not upload proprietary app binaries or raw private packet captures.
- Use synthetic fixtures and redact personal details from logs and screenshots.
- Report security vulnerabilities privately as described in [SECURITY.md](SECURITY.md), not in a public issue.

## Pull requests

Use the pull request template and:

- Add or update tests when behavior changes.
- Update relevant documentation.
- Run the applicable test suite locally when possible; explain any checks you could not run.
- Include screenshots for UI changes, with personal information removed.
