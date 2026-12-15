#!/usr/bin/env bash
# Composes README media from the synthetic Robolectric renders in docs/redesign.
set -euo pipefail
R=$(cd "$(dirname "$0")/../.." && pwd)
SRC=$R/docs/redesign; OUT=$R/docs/media; T=$(mktemp -d)
SERIF=$R/res/font/dm_serif_display.ttf
SANS=${SANS:-/usr/share/fonts/noto/NotoSans-Regular.ttf}; SANSB=${SANSB:-/usr/share/fonts/noto/NotoSans-Bold.ttf}

# phone <src> <width> <out>: rounded screen, thin bezel, soft shadow
phone() {
  local w=$2 h r
  magick "$1" -resize ${w}x "$T/p.png"
  h=$(magick identify -format %h "$T/p.png"); r=$(( w * 11 / 100 ))
  magick "$T/p.png" \( +clone -alpha opaque -fill black -colorize 100 -fill white -draw "roundrectangle 0,0,$((w-1)),$((h-1)),$r,$r" -alpha off \) \
    -alpha off -compose CopyOpacity -composite -compose over \
    -fill none -stroke '#3d373b' -strokewidth 4 -draw "roundrectangle 2,2,$((w-3)),$((h-3)),$((r-2)),$((r-2))" \
    \( +clone -background '#000000' -shadow ${4:-70}x28+0+24 \) +swap -background none -layers merge +repage "$3"
}

bg() { # bg <w> <h> <out>: near-black with a maroon glow
  magick -size ${1}x${2} radial-gradient:'#5a1428'-'#0b0b0c' -resize ${1}x${2}! \
    \( -size ${1}x${2} xc:'#0b0b0c' \) -compose blend -define compose:args=55 -composite "$3"
}

# ---------- hero 2400x1400 ----------
bg 2400 1400 "$T/bg.png"
phone $SRC/light-course.png 330 "$T/a.png"
phone $SRC/dark-aums.png 370 "$T/b.png"
phone $SRC/dark-home.png 430 "$T/c.png"
phone $SRC/dark-course.png 370 "$T/d.png"
phone $SRC/light-campus.png 330 "$T/e.png"
magick "$T/bg.png" \
  -font "$SERIF" -pointsize 128 -fill '#FAF9F7' -gravity north -annotate +0+70 'Amrita Attendance' \
  -font "$SANS" -pointsize 40 -fill '#C9C2C6' -annotate +0+235 'Attendance, AUMS, CGPA and feedback, finally built for a phone.' \
  -font "$SANSB" -pointsize 26 -fill '#FFA4B8' -annotate +0+305 'ANDROID  ·  FREE  ·  OPEN SOURCE  ·  YOUR DATA STAYS ON YOUR PHONE' \
  -gravity northwest \
  "$T/a.png" -geometry +210+560 -composite \
  "$T/e.png" -geometry +1840+560 -composite \
  "$T/b.png" -geometry +560+470 -composite \
  "$T/d.png" -geometry +1450+470 -composite \
  "$T/c.png" -geometry +975+390 -composite \
  -crop 2400x1400+0+0 +repage -strip "$OUT/hero.png"

# ---------- social preview 1280x640 ----------
bg 1280 640 "$T/sbg.png"
phone $SRC/dark-home.png 250 "$T/s1.png"
phone $SRC/light-course.png 230 "$T/s2.png"
magick "$T/sbg.png" \
  -font "$SERIF" -pointsize 78 -fill '#FAF9F7' -gravity northwest -annotate +70+150 'Amrita' -annotate +70+235 'Attendance' \
  -font "$SANS" -pointsize 27 -fill '#C9C2C6' -annotate +72+350 'Attendance, AUMS, CGPA estimate and' -annotate +72+388 'one-tap course feedback for Amrita students.' \
  -font "$SANSB" -pointsize 21 -fill '#FFA4B8' -annotate +72+460 'ANDROID  ·  OPEN SOURCE  ·  ON-DEVICE' \
  "$T/s2.png" -geometry +760+150 -composite \
  "$T/s1.png" -geometry +960+70 -composite \
  -crop 1280x640+0+0 +repage -strip "$OUT/social-preview.png"

# ---------- strips: titled phones on a band ----------
strip() { # strip <out> <bgcolor> <labelcolor> <phone width> pairs...: phones top-aligned, labels on one row
  local out=$1 col=$2 lab=$3 w=$4 sh=$5; shift 5; local ph=() lb=() i=0
  while [ $# -gt 0 ]; do
    phone "$SRC/$1" $w "$T/q$i.png" $sh
    magick "$T/q$i.png" -background none -gravity north -extent $((w+90))x%[h] "$T/q$i.png" 2>/dev/null || magick "$T/q$i.png" -background none -gravity north -extent $((w+90))x$(magick identify -format %h "$T/q$i.png") "$T/q$i.png"
    magick -size $((w+90))x56 xc:none -font "$SANSB" -pointsize 25 -fill "$lab" -gravity center -annotate +0+0 "$2" "$T/l$i.png"
    ph+=("$T/q$i.png"); lb+=("$T/l$i.png"); i=$((i+1)); shift 2
  done
  magick -background none "${ph[@]}" -gravity north +append "$T/row.png"
  magick -background none "${lb[@]}" +append "$T/lab.png"
  local hh; hh=$(magick identify -format %h "$T/row.png")
  magick -size $(magick identify -format %w "$T/row.png")x$((hh+4)) xc:none "$T/row.png" -gravity north -composite \
    "$T/lab.png" -gravity northwest -geometry +0+$((hh-62)) -composite "$T/all.png"
  local rw rh; rw=$(magick identify -format %w "$T/all.png"); rh=$(magick identify -format %h "$T/all.png")
  magick -size $((rw+60))x$((rh+70)) xc:"$col" "$T/all.png" -gravity center -geometry +0-6 -compose over -composite -strip "$out"
}
strip "$OUT/screens-dark.png" '#0B0B0C' '#C9C2C6' 300 70 dark-home.png Home dark-course.png 'Course details' dark-resources.png 'Notes & resources' dark-aums.png AUMS dark-campus.png 'Campus hub'
strip "$OUT/screens-light.png" '#FAF9F7' '#5F585C' 300 22 light-home.png Home light-course-info.png 'Course info' light-resources.png 'Notes & resources' light-aums.png AUMS light-more.png More
strip "$OUT/themes.png" '#141214' '#C9C2C6' 210 70 preset-day-editorial.png Editorial preset-night-classic.png Classic preset-day-blue.png Blue preset-night-green.png Green preset-day-purple.png Purple preset-night-teal.png Teal preset-day-orange.png Orange
rm -rf "$T"; ls -la "$OUT"
