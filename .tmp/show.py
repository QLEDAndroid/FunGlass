s = open('ROADMAP.md', encoding='utf-8-sig').read()
for line in s.splitlines():
    if 'Quick Settings tile' in line or '24dp' in line:
        print(repr(line))
