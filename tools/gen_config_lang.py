"""Adds readable names for the in-game settings screen (Mods > <mod> > Config) to a mod's lang file.

NeoForge builds that screen from the config spec and looks up `<modid>.configuration.<name>` for every section and
setting (the last part of its path). With no entry it shows the raw key. This reads a generated config .toml (run the
game once so it exists), turns each name like `loadingProgress` into "Loading progress", and adds the ones the lang
file lacks. Names you have already written by hand are never touched. The hover text is the setting's comment, as is.

  python tools/gen_config_lang.py <modid> <config.toml> [<more.toml>...]   (run from the repo root)
"""
import json, re, sys, tomllib

def pretty(name):
    words = re.sub(r'([a-z0-9])([A-Z])', r'\1 \2', name).replace('_', ' ').split()
    text = ' '.join(w if w.isupper() and len(w) > 1 else w.lower() for w in words)
    return text[:1].upper() + text[1:]

def names(table, out):
    for k, v in table.items():
        out.add(k)
        if isinstance(v, dict):
            names(v, out)

def main():
    modid, tomls = sys.argv[1], sys.argv[2:]
    path = 'res/assets/%s/lang/en_us.json' % modid
    lang = json.load(open(path, encoding='utf-8'))
    found = set()
    for t in tomls:
        names(tomllib.load(open(t, 'rb')), found)
    added = 0
    for n in sorted(found):
        key = '%s.configuration.%s' % (modid, n)
        if key not in lang:
            lang[key] = pretty(n)
            added += 1
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(lang, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print('added %d names to %s' % (added, path))

main()
