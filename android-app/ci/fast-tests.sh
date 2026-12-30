#!/usr/bin/env bash
# Developer feedback only; not a release verification or a build/sign/publish command.
set -euo pipefail
cd "$(dirname "$0")/.."
profile="${1:-smoke}"
if [[ $# -gt 2 || ( $# -eq 2 && "$2" != --dry-run ) ]]; then
  echo "Usage: $0 {smoke|core|ui|vision} [--dry-run]" >&2
  exit 2
fi
pkg=com.slesdrafts.slengine
smoke=(
  "$pkg.engine.DraftAdviceTest"
  "$pkg.engine.ConditionalNextAdviceTest"
  "$pkg.engine.ComfortListsTest"
  "$pkg.engine.DraftResponsesTest"
  "$pkg.engine.SlesdraftsHeaderTest"
  "$pkg.engine.ServerAvailabilityTest"
  "$pkg.engine.ManualDraftDataTest"
  "$pkg.engine.StrictAdviceAdapterTest"
  "$pkg.engine.LiveTeamFlowTest"
  "$pkg.engine.TeamPlanTest"
  "$pkg.engine.PersonalPickPolicyTest"
  "$pkg.model.FrostOverlayDefaultsTest"
  "$pkg.service.DraftDiagnosticsTest"
  "$pkg.service.CaptureWatchTest"
  "$pkg.service.HudGeometryTest"
  "$pkg.service.HudTextFitTest"
  "$pkg.service.FollowedMarksTest"
  "$pkg.service.FrostConditionalColumnTest"
  "$pkg.service.HudFinalAssignmentTest"
  "$pkg.service.PickExplanationTest"
  "$pkg.ui.FrostIdleHudTest"
  "$pkg.ui.FrostAppearanceTest"
  "$pkg.ui.PermissionSetupStateTest"
  "$pkg.ui.PermissionSetupScreenTest"
  "$pkg.ui.FrostProjectLinksTest"
  "$pkg.ui.HudStylesTest.frost*"
  "$pkg.ui.HudStylesTest.compactFrostDrawsAllThreeRankedPortraitsAtOwnUnclippedRows"
  "$pkg.ui.HudStylesTest.pipSearchWithDefaultGridMarksEndsAtRest"
  "$pkg.ui.HudStylesTest.floatingMenuRestoresLockAndKeepsStyleAndMinimize"
  "$pkg.ui.MainScreenShotTest.teamPreviewFrontDoor"
  "$pkg.ui.MainScreenShotTest.frostPreviewShowsSelectableStyle"
  "$pkg.ui.MainScreenShotTest.lessComfortablePickerShowsSelectedCount"
  "$pkg.ui.MainScreenShotTest.historyPortraitOpensComfortChoiceWithoutOpeningDraft"
  "$pkg.ui.MainScreenShotTest.liveControlsFollowCapture"
  "$pkg.ui.MainScreenShotTest.overlaySettingsAreSeparateAndReachableFromGeneralSettings"
  "$pkg.ui.MainScreenShotTest.recommendedPhone"
  "$pkg.ui.MainScreenShotTest.recommendedTablet"
  "$pkg.ui.MainScreenShotTest.compareLooks"
  "$pkg.ui.MainScreenShotTest.readmeOverlayBehavior"
  "$pkg.vision.FeatureVectorParityTest"
  "$pkg.vision.GridSearchTest"
  "$pkg.vision.ReferenceEngineParityTest"
  "$pkg.vision.MapTextTest"
  "$pkg.vision.FinalBlueAssignmentsTest"
  "$pkg.vision.BlueReassignmentVisionTest"
  "$pkg.vision.FrameCropTest"
)
case "$profile" in
  smoke) tests=("${smoke[@]}");;
  core) tests=("${smoke[@]}" "$pkg.engine.*" "$pkg.model.*" "$pkg.service.*" "$pkg.update.*" "$pkg.relay.*");;
  ui) tests=("${smoke[@]}" "$pkg.ui.MainScreenShotTest" "$pkg.ui.MarkMotionTest" "$pkg.ui.PreviewSizeTest" "$pkg.ui.NothingOldTest" "$pkg.ui.HudStylesTest.quickSelection");;
  vision) tests=("${smoke[@]}" "$pkg.vision.*");;
  *) echo "Unknown profile: $profile (choose smoke, core, ui, vision)" >&2; exit 2;;
esac
args=(gradle :app:testDebugUnitTest --no-daemon --stacktrace)
for test in "${tests[@]}"; do args+=(--tests "$test"); done
printf 'FAST (%s) — developer feedback only, no APK or release approval.\n' "$profile"
printf '%q ' "${args[@]}"; printf '\n'
if [[ "${2:-}" = --dry-run ]]; then exit 0; fi
exec "${args[@]}"
