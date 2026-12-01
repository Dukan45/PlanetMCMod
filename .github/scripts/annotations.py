"""Transforme les erreurs de Gradle / javac en annotations GitHub (::error ...)."""
import re, sys

lignes = open(sys.argv[1], encoding='utf8', errors='replace').read().splitlines()
vues = 0
for i, l in enumerate(lignes):
    m = re.search(r'(src/main/[^\s:]+\.java):(\d+): error: (.*)', l)
    if m:
        suite = ' | '.join(x.strip() for x in lignes[i + 1:i + 4] if x.strip())
        msg = (m.group(3) + ' | ' + suite).replace('%', '%25')
        print(f'::error file={m.group(1)},line={m.group(2)}::{msg[:900]}')
        vues += 1
    elif l.startswith('* What went wrong:'):
        suite = ' | '.join(x.strip() for x in lignes[i + 1:i + 8] if x.strip())
        print(f'::error::{suite[:900]}')
        vues += 1
    if vues >= 20:
        break
