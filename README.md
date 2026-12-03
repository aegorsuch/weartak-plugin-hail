# WearTAK Hail Plugin

## Purpose and Capabilities

Provides optional HAIL pairing, license status, and HAIL detail enrichment for WearTAK position
reports. Plugin can run on a Wear OS watch without requiring the ATAK Companion plugin.

## Status

Work in progress. Host integration, production signing, and device validation
must pass before release.

## Point of Contacts

Project maintainers: repository maintainers.

## Ports Required

No inbound network ports. HAIL licensing and pairing use the vendor SDK's network transport.

## Equipment Required

Wear OS device running Android 11 or later. Internet access required for HAIL licensing and
pairing.

## Equipment Supported

WearTAK host is optional. When present, host must support the versioned PLI detail-provider
contract shipped with this plugin.

## Compilation

TAK.gov CI is the canonical build and release path. CI packages APKs as
`WearTAK-Plugin-Hail-<version>-p<pipeline>.apk`.
CI embeds `5.9.0-p<pipeline>+<commit>` in the APK version name and uses
`5900000 + CI_PIPELINE_IID` as its version code. The pipeline IID must be between
1 and 2094100000; missing or invalid CI identity fails the build. Local builds retain
version name `5.9.0` and version code `2`.
CI rebuilds the pinned [WearTAK plugin SDK](https://git.tak.gov/weartak-plugins/weartak-plugin-sdk)
from source and checks both AAR hashes before building the plugin. The SDK project must allow
read-only access for this project's CI job token.

## Developer Notes

- HAIL is an optional plugin; core must continue sending ordinary PLI without it.
- Plugin configuration and licensing are separate from WearTAK core and require fresh setup.
- Standalone pairing uses the WearTAK device identity format. Same-signer identity matching still
  requires device verification; the plugin never silently replaces an existing pairing identity.
- Do not log or export HAIL credentials, license tokens, or cached license metadata.
- Production signing must use the verified WearTAK signing certificate. CI requires its expected
  SHA-256 fingerprint as a protected variable.
- Host integration accepts `com.aitech.weartak_civ` and `com.weartak.wearos` only when signed
  with the approved WearTAK certificate. The signature-protected service also requires compatible
  host and plugin signing certificates; Play app-signing compatibility must be verified separately.
- See [third-party notices](THIRD_PARTY_NOTICES.md) for HAIL SDK attribution and licensing notes.

## License

Original plugin code is GPL-3.0-only. The bundled HAIL SDK is third-party software and is not
relicensed under GPL; its upstream notices and separate terms apply.
