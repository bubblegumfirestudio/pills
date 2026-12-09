#!/usr/bin/env python3
"""Swap a few synthesized reminder sounds for real recordings that are free to use.

Looks on Wikimedia Commons for public-domain or CC0 recordings, trims them to a short clip and
writes them over the fallback files in app/src/main/res/raw. If anything fails, the fallback
(synthesized) sound stays, so the build never depends on this step.
"""
import json, os, subprocess, sys, tempfile, urllib.parse, urllib.request

RAW = "app/src/main/res/raw"
CREDITS = "app/src/main/assets/sound_credits.txt"
UA = {"User-Agent": "DaydoseBuild/1.0 (https://github.com/bubblegumfirestudio/pills)"}
API = "https://commons.wikimedia.org/w/api.php"

# name -> (search phrases, clip seconds, words a good title should contain)
WANTED = {
    "rooster": (["rooster crowing", "rooster crow", "cock crowing", "gallus crowing"], 6, ["rooster", "cock", "crow", "gallus", "chicken"]),
    "ocean": (["ocean waves crashing", "sea waves beach", "waves on shore"], 7, ["waves", "breakers", "shore"]),
    "birds": (["birdsong morning", "dawn chorus birds", "songbird"], 6, ["bird", "chirp", "warbler", "robin", "blackbird", "dawn chorus"]),
    "rain": (["rain sound", "rainfall", "light rain"], 7, ["rain"]),
    "alarm_clock": (["alarm clock ringing", "mechanical alarm clock", "bell alarm clock"], 5, ["alarm", "clock", "bell"]),
}
OK_LICENSES = ("cc0", "public domain", "pd")
# Titles with these words are music, speech or noisy recordings, not the sound itself.
EXCLUDE = ("song", "music", "march", "anthem", "life on", "polka", "waltz", "hymn", "piano", "band", "orchestra",
           "spoken", "speech", "reading", "poem", "car", "traffic", "road", "voice", "remix")
EXCLUDE_OK = {"birds": ("song",)}


def get(params):
    url = API + "?" + urllib.parse.urlencode(dict(params, format="json"))
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
        return json.load(r)


def candidates(query):
    data = get({
        "action": "query", "generator": "search", "gsrsearch": query + " filetype:audio",
        "gsrnamespace": 6, "gsrlimit": 40, "prop": "imageinfo",
        "iiprop": "url|size|extmetadata|mediatype",
    })
    pages = sorted(data.get("query", {}).get("pages", {}).values(), key=lambda p: p.get("index", 0))
    for p in pages:
        info = (p.get("imageinfo") or [{}])[0]
        meta = info.get("extmetadata", {})
        lic = meta.get("LicenseShortName", {}).get("value", "").strip()
        yield p["title"], info.get("url"), info.get("size", 0), lic


def duration(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
                         capture_output=True, text=True).stdout.strip()
    try:
        return float(out)
    except ValueError:
        return 0.0


def make_clip(src, dest, seconds):
    # Skip leading silence, keep a short clip, even out loudness and fade the ends.
    af = (f"silenceremove=start_periods=1:start_threshold=-45dB,atrim=0:{seconds},"
          f"loudnorm=I=-14:TP=-1.5,afade=t=in:d=0.05,afade=t=out:st={max(seconds - 0.6, 0.5)}:d=0.6")
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", src, "-af", af, "-ac", "1", "-ar", "44100",
                    "-c:a", "libvorbis", "-q:a", "4", dest], check=True)
    return duration(dest)


def main():
    credits = []
    for name, (queries, seconds, words) in WANTED.items():
        done = False
        seen = set()
        for q in queries:
            if done:
                break
            try:
                found = list(candidates(q))
            except Exception as e:  # network trouble: keep the fallback
                print(f"::notice title=Sounds::{name}: search failed ({e}); keeping the built-in sound")
                break
            for title, url, size, lic in found:
                if done or not url or title in seen:
                    continue
                seen.add(title)
                low_title, low_lic = title.lower(), lic.lower()
                if not any(w in low_title for w in words):
                    continue
                if any(x in low_title for x in EXCLUDE if x not in EXCLUDE_OK.get(name, ())):
                    continue
                if " - " in title:  # "Artist - 05 - Track" is how music albums are named
                    continue
                if not (low_lic.startswith(OK_LICENSES) or "public domain" in low_lic or "cc0" in low_lic):
                    continue
                if size > 25_000_000 or "midi" in low_title or title.lower().endswith((".mid", ".midi")):
                    continue
                try:
                    with tempfile.TemporaryDirectory() as tmp:
                        src = os.path.join(tmp, "in" + os.path.splitext(url)[1])
                        req = urllib.request.Request(url, headers=UA)
                        with urllib.request.urlopen(req, timeout=60) as r, open(src, "wb") as f:
                            f.write(r.read())
                        d = duration(src)
                        if d < 1.5:
                            continue
                        dest = os.path.join(RAW, f"sound_{name}.ogg")
                        got = make_clip(src, os.path.join(tmp, "out.ogg"), seconds)
                        if got < 1.5:
                            continue
                        os.replace(os.path.join(tmp, "out.ogg"), dest)
                    page = "https://commons.wikimedia.org/wiki/" + urllib.parse.quote(title.replace(" ", "_"))
                    credits.append(f"{name}: {title} ({lic}) {page}")
                    print(f"::notice title=Sounds::{name}: using {title} ({lic}), {got:.1f} s clip")
                    done = True
                except Exception as e:
                    print(f"{name}: skipped {title}: {e}")
        if not done:
            print(f"::notice title=Sounds::{name}: no free recording found; keeping the built-in sound")
    os.makedirs(os.path.dirname(CREDITS), exist_ok=True)
    with open(CREDITS, "w") as f:
        f.write("Reminder sounds from Wikimedia Commons (public domain or CC0):\n")
        f.write("\n".join(credits) + "\n" if credits else "None. All sounds were made for Daydose.\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
