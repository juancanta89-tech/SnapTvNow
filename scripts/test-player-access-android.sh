#!/usr/bin/env bash
set -euo pipefail
package=com.snaptvnow.tv.playeraccesspilot2
export SNAP_PLAYER_TEST_ADMIN="$(openssl rand -hex 32)"
echo "::add-mask::$SNAP_PLAYER_TEST_ADMIN"
node player-access/pilot-server.mjs &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT
for attempt in {1..50}; do
    if curl --silent --output /dev/null http://127.0.0.1:8765/; then break; fi
    sleep 0.1
done
curl --silent --show-error --output /dev/null http://127.0.0.1:8765/
adb reverse tcp:8765 tcp:8765
bash scripts/test-external-playback-pilot.sh "$package"
adb shell wm size 900x1440
adb shell wm density 220
adb shell am force-stop "$package"
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
test_class='com.snaptvnow.tv.ExternalPlaybackTest'
tests="${test_class}#opensMovieBoxSearchInBrowser,${test_class}#switchesSeparateVideoFilesAndKeepsPlayingAtTheSamePoint,${test_class}#playerStopsAtExpirationAndResumesAfterRenewal"
adb shell am instrument -w -r -e playerTestAdmin "$SNAP_PLAYER_TEST_ADMIN" -e class "$tests" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee playback-test.log
grep -Fx 'OK (3 tests)' playback-test.log
