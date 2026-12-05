#!/bin/sh
# Rebuilds the user guide and puts it inside both apps. Run after every change that people can see.
#   sh tools/guide/build.sh        (needs python3 and Google Chrome / Chromium)
set -e
cd "$(dirname "$0")"
python3 build.py
CHROME=$(command -v google-chrome || command -v chromium || command -v chromium-browser)
"$CHROME" --headless=new --no-sandbox --disable-gpu --no-pdf-header-footer --print-to-pdf="guide.pdf" "file://$PWD/guide.html" >/dev/null 2>&1
mkdir -p ../../iTeam/Resources/Guide ../../android/app/src/main/assets/guide
cp guide.pdf ../../iTeam/Resources/Guide/iTeamGuide.pdf
cp guide.pdf ../../android/app/src/main/assets/guide/iTeamGuide.pdf
rm -f guide.html guide.pdf
echo "guide rebuilt"
