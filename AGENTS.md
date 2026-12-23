# AGENTS.md — Artel VodianoyBase

Follow all shared organization rules in **[artel-oss/.github/ECOSYSTEM_RULES.md](https://github.com/artel-oss/.github/blob/main/ECOSYSTEM_RULES.md)**.

## Project Identity
- Display name: `Artel VodianoyBase`
- Registry id: `vodianoy-base`
- License: Apache-2.0 (+ `NOTICE`)

## Build
- `mvn clean package`

## Release Contract Notes
- Tag strictly as SemVer `vX.Y.Z`.
- Always include meaningful Release Notes (never empty).
- Release bundles use jpackage + *.sha256; the release workflow emits and validates `artel-manifest.json`.
