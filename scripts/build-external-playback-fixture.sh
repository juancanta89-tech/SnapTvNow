#!/usr/bin/env bash
set -euo pipefail

out="${1:-app/build/pilot-fixture}"
mkdir -p "$out"
cat > "$out/fixture.srt" <<'SRT'
1
00:00:00,000 --> 00:00:30,000
Subtitles test
SRT
ffmpeg -hide_banner -loglevel error -y -threads 2 \
  -f lavfi -i 'testsrc2=size=320x180:rate=24' \
  -f lavfi -i 'sine=frequency=440:sample_rate=48000' \
  -f lavfi -i 'sine=frequency=660:sample_rate=48000' \
  -i "$out/fixture.srt" -map 0:v -map 1:a -map 2:a -map 3:s \
  -c:v libx264 -threads:v 2 -preset ultrafast -pix_fmt yuv420p -c:a aac -c:s srt -t 30 \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=spa -metadata:s:s:0 language=spa \
  "$out/pistas.mkv"
for height in 180 360; do
  width=$((height * 16 / 9))
  ffmpeg -hide_banner -loglevel error -y -threads 2 \
    -i "$out/pistas.mkv" -vf "scale=$width:$height" -map 0:v -map 0:a:0 \
    -c:v libx264 -threads:v 2 -preset ultrafast -pix_fmt yuv420p -g 48 -sc_threshold 0 -c:a aac \
    -f hls -hls_time 2 -hls_list_size 0 -hls_playlist_type vod \
    -hls_segment_filename "$out/${height}_%02d.ts" "$out/$height.m3u8"
done
cat > "$out/master.m3u8" <<'HLS'
#EXTM3U
#EXT-X-VERSION:3
#EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="avc1.42c00c,mp4a.40.2",RESOLUTION=320x180
180.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.42c01e,mp4a.40.2",RESOLUTION=640x360
360.m3u8
HLS

for spec in "en:0" "es:1"; do
  language="${spec%:*}"
  track="${spec#*:}"
  ffmpeg -hide_banner -loglevel error -y -threads 2 \
    -i "$out/pistas.mkv" -map "0:a:$track" -c:a copy \
    -f hls -hls_time 2 -hls_list_size 0 -hls_playlist_type vod \
    -hls_segment_filename "$out/audio-${language}_%02d.ts" "$out/audio-$language.m3u8"
done
cat > "$out/multiaudio.m3u8" <<'HLS'
#EXTM3U
#EXT-X-VERSION:3
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="English",LANGUAGE="en",AUTOSELECT=YES,DEFAULT=YES,URI="audio-en.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Español",LANGUAGE="es",AUTOSELECT=YES,DEFAULT=NO,URI="audio-es.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="avc1.42c00c,mp4a.40.2",RESOLUTION=320x180,AUDIO="audio"
180.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS="avc1.42c01e,mp4a.40.2",RESOLUTION=640x360,AUDIO="audio"
360.m3u8
HLS

# Two standalone files with matching duration and content for the in-app pilot demo.
demo="${2:-app/build/pilot-demo}"
mkdir -p "$demo"
for height in 360 720; do
    width=$((height * 16 / 9))
    ffmpeg -hide_banner -loglevel error -y -threads 2 \
      -i "$out/pistas.mkv" -vf "scale=$width:$height" -map 0:v -map 0:a:0 \
      -c:v libx264 -threads:v 2 -preset ultrafast -crf 30 -pix_fmt yuv420p -movflags +faststart \
      -g 48 -sc_threshold 0 -c:a aac -b:a 64k "$demo/quality-$height.mp4"
done
