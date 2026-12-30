# Upstream contribution plan

The original Slengine is maintained by Slesta. Frost-specific changes (branding, defaults, removed controls, UI redesign, publishing/signing) are not prerequisites for functional proposals. Keep reviewable, tested patches separate, rebase them on the current upstream maintainer branch before opening PRs, and never replace their app's chosen defaults.

| Proposal | Independent scope | Before submission |
| --- | --- | --- |
| Recognition optimization | Exact crop/histogram performance + parity tests; no redesign | Existing `upstream/vision-performance` branch; review latest upstream and real-device timing |
| Verified team advice and request provenance | Role classification, legal candidates, separate current/next results | Adapt functional core without Frost renderer, version or data changes; ensure test coverage |
| Grid alternatives and map reuse | Numbered verified alternatives without stale ranks, memoization | Depends on verified advice contract; adapt to upstream API and run tests |
| Own profile familiarity | Cached trophy-observation proxy, neutral missing data, no new network | Standalone upstream-base patch; confirm upstream profile contract and test |
| Soft personal preference | Explicit choices and separately labelled near-tied own recommendation; no false probability | Depends on verified own role and familiarity; keep original server ranking intact |
| Permission setup | Explicit, optional Android permission onboarding | Keep independent from branding/removal/default/UI changes; validate lifecycle and supported devices |
| APK accounting | Read-only archive comparison and preservation checks | Adapt optional generated-data sizing to upstream packaging; compare actual APKs |

Upstream may decide not to adopt any particular user-facing option or design. Core patches must not remove Slengine functionality as a side effect. No upstream PR or public APK is submitted from an unbuilt development snapshot.
