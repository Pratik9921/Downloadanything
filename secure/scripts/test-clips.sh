#!/usr/bin/env bash
# Test pattern and digital silence. Neither input is packaged in Secure.
set -euo pipefail
mkdir -p app/build/videoTest
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=256x144:rate=15 -t 2 -an -c:v libx264 -bf 0 -pix_fmt yuv420p app/build/videoTest/picture.mp4
ffmpeg -loglevel error -y -f lavfi -i anullsrc=r=48000:cl=stereo -t 2 -c:a aac app/build/videoTest/sound.m4a
