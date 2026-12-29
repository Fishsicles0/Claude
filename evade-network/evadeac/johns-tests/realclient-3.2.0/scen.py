# name, lane, mode, cheat, mult, seconds, setup commands, every(n sec) commands, extra ctl
# lanes: A movement/world, B combat (cheater B, partner P)
S=[]
def s(name,lane,mode,cheat,mult=1.0,sec=14,setup=(),every=None,**x): S.append(dict(name=name,lane=lane,mode=mode,cheat=cheat,mult=mult,sec=sec,setup=list(setup),every=every,x=x))
C="0 -60 5"; W=dict(center="0,0,18")
A0=["clear {n}","effect clear {n}","effect give {n} saturation infinite 0 true","gamemode survival {n}","ride {n} dismount"]
OPEN=["fill 45 -60 -15 75 -55 15 air","tp {n} 60 -60 0 0 0"]; TOWER=["tp {n} 60 -42 0 0 0"]
s("FAIR walk","A","walk","",1,20,["tp {n} "+C],**W)
s("FAIR circle","A","circle","",1,14,OPEN)
s("FAIR invwalk","A","invwalk","",1,30,OPEN+["give {n} dirt 64","give {n} stone 640"])
s("FAIR circlejump","A","circlejump","",1,14,OPEN)
for c,m in [("speed",1.05),("speed",1.3),("airspeed",1.1),("glide",1),("fly",1),("highjump",1.2),("airjump",1),("strafe",1),("fastfall",1)]:
    s(f"{c} {m}","A","walk",c,m,18,["tp {n} "+C],**W)
s("spider","A","fwd","spider",1,8,["tp {n} 60 -60 38 0 0"],(4,["tp {n} 60 -60 38 0 0"]))
s("bhop 0.45","A","circlejump","bhop",.45,12,OPEN)
s("bhop 0.32","A","circlejump","bhop",.32,12,OPEN)
s("longjump","A","circle","longjump",1.0,12,OPEN)
s("step 1","A","fwd","step",1.0,12,["tp {n} 80 -60 0 0 0"],(3,["tp {n} 80 -60 0 0 0"]))
s("step 2","A","fwd","step",2.0,12,["tp {n} 84 -60 0 0 0"],(3,["tp {n} 84 -60 0 0 0"]))
HIGH=["tp {n} 60 10 0 0 0"]
s("nofall","A","idle","nofall",1,16,HIGH,(5,HIGH))
s("groundtrue","A","circlejump","groundtrue",1,12,OPEN)
s("antihunger","A","circle","antihunger",1,14,OPEN)
s("noslow eat","A","usefwd","noslow",1,14,OPEN+["item replace entity {n} weapon.mainhand with golden_apple 64","effect clear {n} saturation"])
s("noslow bow","A","usefwd","noslow",1,14,OPEN+["item replace entity {n} weapon.mainhand with bow","give {n} arrow 64"])
s("noweb","A","fwd","noweb",1,10,["tp {n} 100 -60 -8 0 0"],(4,["tp {n} 100 -60 -8 0 0"]))
s("jesus","A","fwd","jesus",1,12,["tp {n} 120 -59 -10 0 0"],(5,["tp {n} 120 -59 -10 0 0"]))
s("waterspeed 1.2","A","fwd","waterspeed",1.2,12,["tp {n} 120 -61 -10 0 0"],(5,["tp {n} 120 -61 -10 0 0"]))
s("fastladder","A","fwd","fastladder",.2872,10,["tp {n} 64 -60 38 0 0"],(4,["tp {n} 64 -60 38 0 0"]))
s("nolevitation","A","circle","nolevitation",1,12,OPEN+["effect give {n} levitation infinite 1"])
s("creativefly","A","circle","creativefly",1,10,OPEN)
s("elytrafly","A","fwd","elytrafly",1.0,10,["item replace entity {n} armor.chest with elytra","tp {n} 60 0 -100 0 10"],(5,["tp {n} 60 0 -100 0 10"]))
s("elytraboost .05","A","fwd","elytraboost",.05,12,["item replace entity {n} armor.chest with elytra","tp {n} 60 30 -100 0 10"],(6,["tp {n} 60 30 -100 0 10"]))
s("FAIR elytra","A","fwd","elytraboost",0,14,["item replace entity {n} armor.chest with elytra","tp {n} 60 40 -100 0 10"],(7,["tp {n} 60 40 -100 0 10"]))
BOAT=["tp {n} 120 -60 -12 0 0","kill @e[type=oak_boat]","summon oak_boat 120 -60 -8","ride {n} mount @e[type=oak_boat,limit=1]"]
s("FAIR boat","A","fwd","",1,10,BOAT)
s("boatfly","A","fwd","boatfly",1,10,BOAT)
s("boatspeed","A","fwd","boatspeed",.8,8,BOAT)
s("phase","A","fwd","phase",1,10,["tp {n} 60 -60 38 0 0"],(4,["tp {n} 60 -60 38 0 0"]))
s("vclip 3","A","idle","vclip",3,12,["tp {n} 60 -50 24 0 0"],(4,["tp {n} 60 -50 24 0 0"]))
s("hclip 4","A","circle","hclip",4,12,OPEN)
s("timer 1.05","A","circle","timer",1.05,35,OPEN)
s("timer 1.3","A","circle","timer",1.3,12,OPEN)
s("timer 0.7","A","circle","timer",.7,45,OPEN)
s("blink 20t","A","circle","blink",20,14,OPEN)
s("fakelag 8t","A","circle","fakelag",8,14,OPEN)
s("pingspoof","A","circle","pingspoof",1,14,OPEN)
s("pongdrop","A","circle","pongdrop",1,16,OPEN)
s("pongmute","A","circle","pongmute",1,30,OPEN)
s("ponghold","A","circle","ponghold",1,24,OPEN)
s("notickend","A","circle","notickend",1,12,OPEN)
s("omnisprint back","A","back","omnisprint",1,10,OPEN)
s("omnisprint side","A","side","omnisprint",1,10,OPEN)
s("hungersprint","A","circle","hungersprint",1,18,OPEN+["effect clear {n}","gamerule natural_health_regeneration false","effect give {n} hunger 6 255 true"])
s("sneakfast","A","sneakfwd","sneakfast",1,10,OPEN)
DROP=["fill 38 -60 -20 42 -58 -12 stone","tp {n} 40 -57 -19 0 0"]
s("FAIR drop off","A","fwd","",1,12,DROP,(4,DROP))
s("reversestep","A","fwd","reversestep",1.0,12,DROP,(4,DROP))
LOW=["fill 66 -58 -20 71 -58 40 stone","tp {n} 68 -60 -18 0 0"]
s("FAIR low jumps","A","fwdjump","",1,12,LOW,(4,LOW))
s("nojumpdelay","A","fwdjump","nojumpdelay",1,12,LOW,(4,LOW))
D=["give {n} dirt 64","give {n} dirt 64"]
for c in ("scaffold","scaffoldrot"): s(c,"A","fwdwalk",c,1,10,["fill 58 -50 0 62 -50 40 air","tp {n} 60 -48.9 -2 0 10"]+D,(5,["fill 58 -50 0 62 -50 40 air","tp {n} 60 -48.9 -2 0 10"]))
s("tower","A","idle","tower",1,10,OPEN+D,(5,["fill 59 -60 -1 61 -40 1 air","tp {n} 60 -60 0"]))
s("airplace","A","circle","airplace",1,10,OPEN+D)
s("fastplace","A","useidle","fastplace",1,10,OPEN+D+["give {n} dirt 64"],(3,["fill 55 -60 -5 65 -56 5 air"]))
s("nuker insta","A","circle","nuker",5,10,["fill 52 -60 52 68 -60 68 short_grass","tp {n} 60 -60 60"],(3,["fill 52 -60 52 68 -60 68 short_grass"]))
s("nuker solid","A","idle","nukersolid",1,12,["fill 57 -60 57 63 -59 63 dirt","fill 60 -60 60 60 -58 60 air","tp {n} 60.5 -60 60.5","give {n} diamond_shovel"])
s("fastbreak .7","A","idle","fastbreak",.7,14,["fill 55 -63 55 65 -61 65 stone","fill 55 -60 55 65 -57 65 air","tp {n} 60.5 -60 60.5","item replace entity {n} weapon.mainhand with diamond_pickaxe"],(2,["fill 55 -63 55 65 -61 65 stone","tp {n} 60.5 -60 60.5"]))
CH=["fill 70 -60 60 76 -57 66 air","setblock 73 -60 63 chest"]+[f"item replace block 73 -60 63 container.{i} with {['diamond','bread','iron_ingot','string','arrow','bone'][i%6]}" for i in range(0,18)]
s("cheststeal","A","idle","cheststeal",3,12,CH+["tp {n} 73.5 -60 61 0 40"],(4,CH[1:]),chest="73,-60,63")
s("cheststeal slow","A","idle","cheststeal",-3,20,CH+["tp {n} 73.5 -60 61 0 40"],(5,CH[1:]),chest="73,-60,63")
s("ghosthand","A","idle","ghosthand",1,10,CH+["fill 71 -60 62 75 -57 62 stone","tp {n} 73.5 -60 60.5 0 40"],chest="73,-60,63")
s("chestaura noaim","A","idle","chestaura",1,10,CH+["tp {n} 73.5 -60 60.5 180 0"],chest="73,-60,63")
s("invmove","A","circle","invmove",1,12,OPEN+["give {n} dirt 64","give {n} stone 64"])
s("autoarmor","A","circle","autoarmor",1,12,OPEN,(4,["clear {n}","give {n} dirt 576","give {n} diamond_chestplate"]))
s("autototem","A","circle","autototem",1,12,OPEN+["item replace entity {n} inventory.5 with totem_of_undying","item replace entity {n} inventory.6 with totem_of_undying","item replace entity {n} inventory.7 with totem_of_undying","item replace entity {n} inventory.8 with totem_of_undying"],(3,["damage {n} 1000 minecraft:generic"]))
s("derp","A","circle","derp",1,8,OPEN)
s("spin 60","A","circle","spin",60,8,OPEN)
s("rot360","A","circle","rot360",1,10,OPEN)
s("regen pkts","A","idle","regen",1,8,OPEN)
KB=["summon armor_stand 60 -60 2"]; KBE=(1,["damage {n} 0.1 minecraft:mob_attack by @e[type=armor_stand,limit=1]"])
s("FAIR kb","A","circle","",1,12,OPEN+KB,KBE)
s("antikb 0","A","circle","antikb",0,14,OPEN+KB,KBE)
s("antikb .6","A","circle","antikb",.6,14,OPEN+KB,KBE)
s("antikbh .8","A","circle","antikbh",.8,14,OPEN+KB,KBE)
for k in "bigpos nanpos creative badslot badclick digface negseq flyabil respawn spectate wake ridejump elytra paddle anvil book bundle tab keepalive tpconfirm dupinput selfhit ghosthit".split():
    s("pkt "+k,"A","circle","pkt:"+k,1,5,OPEN)
# combat. click: human = also clicks 7-11 CPS, timed = waits for the cooldown (1.9+ style), none = only the cheat hits
B=["give {n} diamond_sword","attribute {n} attack_speed base reset","execute as @a run attribute @s knockback_resistance base reset"]; F="fight"; NC=dict(click="none")
OLD=["attribute {n} attack_speed base set 1024"]  # 1.8-style server: no hit cooldown, like Evade Network
s("FAIR fight","B",F,"",1,40,B)
s("FAIR fight timed","B",F,"",1,40,B,click="timed")
s("FAIR fight 1.8","B",F,"",1,40,B+OLD)
for c,m,sec in [("aura",3,14),("auralock",3,30),("aurawall",4.5,12),("auracrit",3,12),("aurasnap",3,20),("aurapost",3,16),("multiaura",1,10),("tpaura",1,10)]:
    s(f"{c} {m}","B","walk",c,m,sec,B,center="200,0,3")
for c,m,sec in [("critspacket",1,16),("superkb",1,20),("keepsprint",1,24),("hitbox",.4,30),("hitbox",.15,40),("attrswap",1,16),("macedmg",1,14)]:
    s(f"{c} {m}","B",F,c,m,sec,B,**NC)
s("autoblock 1","B",F,"autoblock",1,14,B+["item replace entity {n} weapon.offhand with shield"],**NC)
s("keepsprint 1.8","B",F,"keepsprint",1,20,B+OLD)
STILL=["execute as @a run attribute @s knockback_resistance base set 1"]  # the target stands still, so the extra hundredths are really used
for m in (3.1,3.2,3.5): s(f"reach {m}","B",F,"",1,30,B+STILL,reach=str(m),partner="idle")
for c,m in [("aurasmooth",3),("trigger",1)]: s(f"LONG {c} {m}","B",F,c,m,75,B,**NC)
s("LONG trigger 1.8","B",F,"trigger",1,60,B+OLD,**NC)
s("LONG reach 3.1","B",F,"",1,120,B+STILL,reach="3.1",partner="idle")
s("LONG aimassist 6","B",F,"aimassist",6,75,B)
s("fakelag fight 8t","B",F,"fakelag",8,30,B)
s("LONG autoclick 16","B",F,"autoclick",16,40,B+OLD)
s("LONG autoclick 22","B",F,"autoclick",22,30,B+OLD)
s("LONG FAIR fight","B",F,"",1,120,B)
KBX=["attribute {n} explosion_knockback_resistance base set 1","attribute {n} knockback_resistance base set 1"]
s("crystal","B","idle","crystal",1,16,["effect give @a resistance infinite 4 true","fill 198 -60 -3 206 -57 6 air","give {n} end_crystal 64","setblock 202 -61 2 obsidian"]+KBX,partner="idle")
B=B+["attribute {n} explosion_knockback_resistance base reset","attribute {n} knockback_resistance base reset"]
s("autopot","B",F,"autopot",1,20,B+["item replace entity {n} hotbar.%d with splash_potion"%i for i in range(1,9)])

# the same places without any cheat: nothing may alert
T=lambda c:(4,[c])
for nm,mode,setup,ev in [
 ("wall","fwd",["tp {n} 60 -60 38 0 0"],T("tp {n} 60 -60 38 0 0")),
 ("step 1","fwd",["tp {n} 80 -60 0 0 0"],T("tp {n} 80 -60 0 0 0")),
 ("ladder","fwd",["tp {n} 64 -60 38 0 0"],T("tp {n} 64 -60 38 0 0")),
 ("web","fwd",["tp {n} 100 -60 -8 0 0"],T("tp {n} 100 -60 -8 0 0")),
 ("water top","fwd",["tp {n} 120 -59 -10 0 0"],T("tp {n} 120 -59 -10 0 0")),
 ("water deep","fwd",["tp {n} 120 -61 -10 0 0"],T("tp {n} 120 -61 -10 0 0")),
 ("levitation","circle",OPEN+["effect give {n} levitation infinite 1"],None),
 ("eat","usefwd",OPEN+["item replace entity {n} weapon.mainhand with golden_apple 64","effect clear {n} saturation"],None),
 ("bow","usefwd",OPEN+["item replace entity {n} weapon.mainhand with bow","give {n} arrow 64"],None),
 ("sneak","sneakfwd",OPEN,None),("side","side",OPEN,None),("back","back",OPEN,None),
 ("place","useidle",OPEN+D+["give {n} dirt 64"],(3,["fill 55 -60 -5 65 -56 5 air"])),
 ("high fall","idle",HIGH+["effect give {n} resistance infinite 4 true"],(5,HIGH)),
 ("speed 2","circlejump",OPEN+["effect give {n} speed infinite 1"],None),
 ("jump boost","circlejump",OPEN+["effect give {n} jump_boost infinite 2"],None),
 ("slow","circlejump",OPEN+["effect give {n} slowness infinite 1"],None),
]: s("FAIR "+nm,"A",mode,"",1,12,setup,ev)
s("FAIR chores","A","chores","",1,120,CH+["tp {n} 73.5 -60 60 0 40","give {n} diamond_pickaxe","give {n} dirt 64","give {n} golden_apple 64","give {n} bow","give {n} arrow 64"],(25,CH[1:]+["tp {n} 73.5 -60 60 0 40","give {n} dirt 64"]),chest="73,-60,63")
s("FAIR fight kb2","B",F,"",1,60,["give {n} diamond_sword[enchantments={{knockback:2,sharpness:1}}]","attribute {n} attack_speed base reset"])

# 3.1.0
CF=dict(chest="73,-60,63"); HU=["kill @e[type=iron_golem]","summon iron_golem 74.6 -60 61.5 {{NoAI:1b,Health:1000f,attributes:[{{id:max_health,base:1000}}]}}"]
s("new screenaura","A","idle","screenaura",1,20,CH+HU+["tp {n} 73.5 -60 61 0 40"],**CF)
s("FAIR new chest then hit","A","idle","chesthuman",1,30,CH+HU+["tp {n} 73.5 -60 61 0 40"],**CF)
AN=["kill @e[type=husk]","fill 50 -61 -12 72 -61 12 obsidian","fill 50 -60 -12 72 -56 12 air","effect give {n} resistance infinite 4 true","attribute {n} explosion_knockback_resistance base set 1","give {n} respawn_anchor 64","give {n} glowstone 64","give {n} diamond_sword","tp {n} 60.5 -60 0.5 0 20"]
END=["attribute {n} explosion_knockback_resistance base reset"]
s("new anchor 1t","A","idle","anchor",1,14,AN)
s("FAIR new anchor 4t","A","idle","anchor",4,30,AN)
SU=["fill 50 -60 -12 72 -56 12 air","give {n} obsidian 64","give {n} obsidian 64","tp {n} 60.5 -60 0.5 0 80"]; SE=(1.9,["fill 58 -60 -2 62 -60 2 air"])
s("new surround 0t","A","idle","surround",0,14,END+SU,SE)
s("FAIR new surround 4t","A","idle","surround",4,20,SU,SE)
s("new stab 12t","A","idle","stab",12,14,OPEN+["give {n} iron_spear"])
s("FAIR new stab","A","idle","stabhuman",1,20,OPEN+["give {n} iron_spear"])
s("new repeatpos","A","idle","repeatpos",1,10,OPEN)
s("new brandswap","A","circle","brandswap",1,10,OPEN)
s("new skinblink","A","circle","skinblink",1,12,OPEN)
WC=(2,["execute at {n} run summon wind_charge ~ ~0.4 ~ {{Motion:[0.0,-1.0,0.0]}}"])
s("new noexplosion","A","circle","noexplosion",1,20,OPEN,WC)
s("FAIR new windcharge","A","circle","",1,30,OPEN,WC)
s("FAIR new windcharge idle","A","idle","",1,24,OPEN,WC)
s("FAIR new tnt","A","circlejump","",1,24,OPEN+["effect give {n} resistance infinite 4 true"],(2.5,["execute at {n} run summon tnt ~1 ~ ~ {{fuse:1,explosion_power:0.5f}}"]))
PI=B+["tp {n} 200 -60 0 0 0","tp CheatA%s 200 -60 1.4 0 0"%globals().get('px','E'),"tp Fair%s 200 -60 2.7 0 0"%globals().get('px','E'),"execute as @a run attribute @s knockback_resistance base set 1"]
s("solo pierce","B","idle","pierce",1,14,PI,(4,PI[-4:-1]),partner="idle")
s("FAIR solo nearest","B","idle","nearest",1,40,PI,(4,PI[-4:-1]),partner="idle")
s("FAIR aoe slot","A","circle","",1,10,OPEN+["give {n} dirt 64","aoeslot {n}"])
s("FAIR aoe place","A","useidle","",1,12,OPEN+D,(3,["fill 45 -60 -15 75 -45 35 air"]))
s("FAIR aoe chores","A","chores","",1,60,CH+["tp {n} 73.5 -60 60 0 40","give {n} diamond_pickaxe","give {n} dirt 64","give {n} golden_apple 64","give {n} bow","give {n} arrow 64"],(25,CH[1:]+["tp {n} 73.5 -60 60 0 40","give {n} dirt 64"]),chest="73,-60,63")
s("FAIR aoe fight","B",F,"",1,30,B)

# 3.2.0: the same cheats on mobs
def zoo(ai=True):
    h="Health:1000f,PersistenceRequired:1b,attributes:[{{id:max_health,base:1000}}]"+("" if ai else ",NoAI:1b")
    return ["kill @e[type=!player]"]+["summon %s %s -60 %s {{%s%s}}"%(t,x,z,h,q) for t,x,z,q in [("husk",62,3,""),("husk",57,4,",IsBaby:1b"),("cow",60,6,""),("pig",64,5,",Age:-24000"),("slime",56,0,",Size:1"),("spider",65,-3,""),("chicken",59,-4,""),("wolf",61,-5,""),("skeleton",66,1,"")]]
M=dict(mobs=1); MO=OPEN+["give {n} diamond_sword"]
KM=["kill @e[type=!player]"]
s("FAIR MOB fight","A","fight","",1,60,MO+zoo(),**M)
s("FAIR MOB fight timed","A","fight","",1,40,MO+zoo(),click="timed",**M)
s("FAIR MOB fight 1.8","A","fight","",1,40,MO+zoo()+OLD,**M)
MO=MO+["attribute {n} attack_speed base reset"]
for c,m,sec in [("aura",3,20),("auralock",3,30),("aurasnap",3,20),("multiaura",1,14),("hitbox",.4,40),("hitbox",.2,60)]:
    s(f"MOB {c} {m}","A","fight" if c=="hitbox" else "walk",c,m,sec,MO+zoo(),center="60,0,3",**dict(M,**(NC if c=="hitbox" else {})))
for m in (3.2,3.5,4.5): s(f"MOB reach {m}","A","fight","",1,40,MO+zoo(False),reach=str(m),**M)
s("FAIR MOB still","A","fight","",1,40,MO+zoo(False),**M)
s("MOB cleanup","A","idle","",1,1,KM+["attribute {n} attack_speed base reset"])
