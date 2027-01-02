#!/usr/bin/env bash
# Test pattern and digital silence. Neither input is packaged in Secure.
set -euo pipefail
mkdir -p app/build/videoTest
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=256x144:rate=15 -t 2 -an -c:v libx264 -bf 0 -pix_fmt yuv420p app/build/videoTest/picture.mp4
ffmpeg -loglevel error -y -f lavfi -i anullsrc=r=48000:cl=stereo -t 2 -c:a aac app/build/videoTest/sound.m4a
# Small synthetic pattern and a low-level test tone for an audible browser media session.
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=128x72:rate=8 -f lavfi -i sine=frequency=480:sample_rate=24000 -t 18 -af volume=0.08 -c:v libvpx -deadline realtime -b:v 48k -c:a libopus -b:a 20k app/build/videoTest/loop.webm
ffmpeg -loglevel error -y -i app/build/videoTest/loop.webm -c:v libx264 -bf 0 -pix_fmt yuv420p -c:a aac -movflags faststart app/build/videoTest/loop.mp4
