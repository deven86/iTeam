#!/usr/bin/env python3
"""Builds translations for both apps from l10n/<lang>.json (English phrase -> translation).
iPhone: iTeam/Resources/Localizable.xcstrings   Android: android/app/src/main/assets/l10n/<lang>.json
Keys in l10n/*.json are the phrases as written in code (Swift/Kotlin escapes); they are unescaped here."""
import json, glob, os
LANGS = ["hi", "mr"]
def unesc(s):
    return s.replace('\\"', '"').replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\")
tables = {}
for l in LANGS:
    p = f"l10n/{l}.json"
    tables[l] = {unesc(k): v for k, v in (json.load(open(p, encoding="utf-8")) if os.path.exists(p) else {}).items() if v}
strings = {}
for l, t in tables.items():
    for k, v in t.items():
        strings.setdefault(k, {"localizations": {}})["localizations"][l] = {"stringUnit": {"state": "translated", "value": v}}
os.makedirs("iTeam/Resources", exist_ok=True)
json.dump({"sourceLanguage": "en", "strings": dict(sorted(strings.items())), "version": "1.0"},
          open("iTeam/Resources/Localizable.xcstrings", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
os.makedirs("android/app/src/main/assets/l10n", exist_ok=True)
for l, t in tables.items():
    json.dump(t, open(f"android/app/src/main/assets/l10n/{l}.json", "w", encoding="utf-8"), ensure_ascii=False)
print({l: len(t) for l, t in tables.items()})
