import nbtlib,sys
from nbtlib import Byte, Int
f=nbtlib.load(sys.argv[1]); d=f['Data']
df=d['DragonFight']; df['NeedsStateScanning']=Byte(0); df['DragonKilled']=Byte(1); df['PreviouslyKilled']=Byte(1)
df.pop('Dragon',None)
gr=d['game_rules']; gr['minecraft:mob_griefing']=Byte(0); gr['minecraft:fire_spread_radius_around_player']=Int(0)
d['LevelName']=nbtlib.String('world_the_end')
f.save()
print(d['DragonFight'], d.get('spawn'))
