#!/usr/bin/env bash
set -euo pipefail

package=com.snaptvnow.tv.playbackpilot2
component="$package/com.snaptvnow.tv.ExternalPlaybackActivity"
adb install app/build/outputs/apk/debug/app-debug.apk

is_listed() {
    adb shell cmd package query-activities --components -p "$package" "$@" |
        tr -d '\r' | grep -F "$component"
}

resolves() {
    local description="$1"
    shift
    if ! is_listed "$@"; then
        echo "Android omitted SNAPTVNOW for $description" >&2
        exit 1
    fi
    echo "Android resolved SNAPTVNOW for $description"
}

view=(-a android.intent.action.VIEW -c android.intent.category.BROWSABLE)
resolves 'untyped MP4 link with multiple dots' "${view[@]}" -d https://example.invalid/title.es.720p.mp4
resolves 'untyped MKV link' "${view[@]}" -d https://example.invalid/title.mkv
resolves 'untyped HLS link' "${view[@]}" -d https://example.invalid/title.m3u8
resolves 'HTTPS video with generic MIME' "${view[@]}" -d https://example.invalid/video -t application/octet-stream
resolves 'typed MP4' "${view[@]}" -d https://example.invalid/video -t application/mp4
resolves 'HLS MIME' "${view[@]}" -d https://example.invalid/stream -t application/vnd.apple.mpegurl
resolves 'generic content URI' "${view[@]}" -d content://example.invalid/file -t application/octet-stream
resolves 'untyped content URI' "${view[@]}" -d content://example.invalid/file
resolves 'shared video' -a android.intent.action.SEND -t video/mp4

if is_listed "${view[@]}" -d https://example.invalid/index.html; then
    echo "SNAPTVNOW unexpectedly handles ordinary web pages" >&2
    exit 1
fi

adb shell am start -W -n "$component" -a android.intent.action.VIEW -d https://example.invalid/test.mp4 -t video/mp4
adb shell uiautomator dump /sdcard/snaptvnow-pilot.xml
adb shell cat /sdcard/snaptvnow-pilot.xml | grep -F 'Abrir video externo en SNAPTVNOW'
