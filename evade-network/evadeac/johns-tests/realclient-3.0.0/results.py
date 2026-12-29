# results.py : final.py's table -> RESULTS.md and the README's results section
import subprocess,re
out=subprocess.run(['python3','-I','/tmp/rt/final.py'],capture_output=True,text=True).stdout
tab,tail=out.split('\nCHEATS ',1); rows=tab.strip().split('\n')
R='/home/user/Claude/evade-network/evadeac/'
m=re.match(r'(\d+): EvadeAC (\d+), Grim (\d+)',tail); n,e,g=map(int,m.groups())
fair=[r for r in rows[2:] if 'FAIR' in r]; ch=[r for r in rows[2:] if 'FAIR' not in r]
eq=sum(r.split('|')[2].strip()=='quiet' for r in fair); gq=sum(r.split('|')[3].strip()=='quiet' for r in fair)
gn=sum('not run' not in r for r in fair)
miss=lambda i:', '.join(r.split('|')[1].strip() for r in ch if 'nothing' in r.split('|')[i])
note=f"""EvadeAC gave an alert in **{e} of {n}** cheat tests, Grim in **{g} of {n}**. Fair play: EvadeAC stayed quiet in {eq} of {len(fair)} tests, Grim in {gq} of the {gn} it ran.

- EvadeAC gave no alert for: {miss(2)}.
- Grim gave no alert for: {miss(3)}.
- `pkt bundle` is a broken packet the server itself disconnects at once.

Read this with care. We wrote the cheats ourselves and EvadeAC was tuned on them, so these numbers favour EvadeAC. To balance that, Grim got two full runs and counts as catching a cheat if it flagged anything in either one, with its default settings. Grim also blocks some cheats without a flag, which is not counted here. Only three players were online, all on Minecraft 1.21.11. Tests whose setup turned out to be wrong were repeated on both. EvadeAC's column joins one full run with reruns after the last fixes, so not every test ran on the very last build."""
open(R+'johns-tests/realclient-3.0.0/RESULTS.md','w').write("# EvadeAC 3.0.0 and Grim 2.3.75, same tests\n\n"+note+"\n\nThe table shows up to three alert names per test. \"pkt\" tests send one kind of broken packet, \"LONG\" tests run two minutes, \"FAIR\" tests use no cheat at all.\n\n"+'\n'.join(rows)+'\n')
p=R+'README.md'; s=open(p).read()
s=re.sub(r'<!-- RESULTS -->.*?(?=\n## Build)',lambda _:'<!-- RESULTS -->\n'+note+"\n\nEvery test is listed in `johns-tests/realclient-3.0.0/RESULTS.md`.\n",s,flags=re.S); open(p,'w').write(s)
print(note)
