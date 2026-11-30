# Generates the command script that builds "TedPhysics Test Range" on the test server.
# Flat world: bedrock, 100 stone, 3 dirt, grass. Ground top block y=40, stand at y=41.
G=40; S=41
cmds=[]
def c(x): cmds.append(x)
def sign(x,y,z,lines,rot=8,wall=None):
    msgs=",".join("'\"%s\"'"%l.replace('"','').replace("'","") for l in (lines+["","","",""])[:4])
    block=f"oak_wall_sign[facing={wall}]" if wall else f"oak_sign[rotation={rot}]"
    c(f"setblock {x} {y} {z} {block}{{front_text:{{messages:[{msgs}]}}}}")
def chest(x,y,z,items,facing="north"):
    parts=[]
    for i,(iid,n) in enumerate(items):
        parts.append(f'{{Slot:{i}b,id:"{iid}",count:{n}}}')
    c(f"setblock {x} {y} {z} chest[facing={facing}]{{Items:[{','.join(parts)}]}}")
def fill(a,b,block): c(f"fill {a[0]} {a[1]} {a[2]} {b[0]} {b[1]} {b[2]} {block}")

c("forceload add -16 -24 207 96")
c("forceload add 208 -24 440 96")
c("sleep 15")
for g in ["doDaylightCycle false","doWeatherCycle false","doMobSpawning false","keepInventory true","doInsomnia false","doPatrolSpawning false","doTraderSpawning false"]:
    c(f"gamerule {g}")
c("time set 6000"); c("weather clear"); c("difficulty peaceful")
c(f"setworldspawn 0 {S} -8")
# road
fill((-6,G,-7),(430,G,-5),"minecraft:dirt_path")
sign(0,S,-11,["TED'S TEST RANGE","Walk east (+X)","along the path.","Stations A-D"],rot=0)
sign(2,S,-11,["Survival for","tunnels + fiber.","/gamemode creative","for building."],rot=0)

# ---------- A: dirt tunnels ----------
sign(6,S,-4,["A: DIRT TUNNELS","Dig in Survival.","H = stress view","Kit chest here"])
chest(7,S,-4,[("minecraft:diamond_shovel",1),("minecraft:diamond_pickaxe",1),("minecraft:oak_log",64),("minecraft:oak_planks",64),
              ("minecraft:cobblestone",64),("minecraft:torch",64),("tedphysics:log_hook",1),("minecraft:oak_log",64),("minecraft:cooked_beef",32)])
# A1 big dirt mound
fill((10,S,0),(39,S+11,29),"minecraft:dirt"); fill((10,S+12,0),(39,S+12,29),"minecraft:grass_block")
sign(24,S,-4,["A1 BIG DIRT HILL","Dig any tunnel.","1-wide: ~6 ok,","then it creaks"])
# A2 mouths of 1, 2 and 3 wide
fill((50,S,0),(69,S+7,24),"minecraft:dirt"); fill((50,S+8,0),(69,S+8,24),"minecraft:grass_block")
fill((52,S,0),(52,S+1,0),"minecraft:air"); fill((57,S,0),(58,S+1,0),"minecraft:air"); fill((63,S,0),(65,S+1,0),"minecraft:air")
sign(52,S+3,-1,["A2: 1 wide","dig 10 in:","creaks ~7"],wall="north")
sign(57,S+3,-1,["A2: 2 wide","dig 6 in:","creaks ~4"],wall="north")
sign(64,S+3,-1,["A2: 3 wide","dig 2 in:","too wide,","caves in"],wall="north")
# A3 thin crust over a hollow (void above)
fill((80,S,0),(110,S+8,24),"minecraft:dirt"); fill((80,S+9,0),(110,S+9,24),"minecraft:grass_block")
fill((82,S+3,2),(94,S+6,22),"minecraft:air")      # 1-block crust over a 2-high tunnel
fill((97,S+5,2),(108,S+7,22),"minecraft:air")     # 3-block crust
sign(86,S,-4,["A3 LEFT","hollow above:","only 1 dirt","over a tunnel"])
sign(102,S,-4,["A3 RIGHT","hollow above,","3 dirt thick","over a tunnel"])
# A4 stone ceiling
fill((120,S,0),(139,S+7,24),"minecraft:dirt"); fill((120,S+2,0),(139,S+2,24),"minecraft:stone")
fill((120,S+8,0),(139,S+8,24),"minecraft:grass_block")
sign(129,S,-4,["A4 STONE ROOF","stone layer at","head height:","never caves in"])
# A5 world-made tunnels (not dug by a player)
fill((150,S,0),(169,S+7,24),"minecraft:dirt"); fill((150,S+8,0),(169,S+8,24),"minecraft:grass_block")
fill((154,S,0),(154,S+1,16),"minecraft:air"); fill((161,S,0),(163,S+1,16),"minecraft:air")
c("setblock 154 %d 8 minecraft:torch"%S); c("setblock 162 %d 8 minecraft:torch"%S)
sign(156,S,-4,["A5 CAVE-LIKE","made by world,","not you: stays.","Dig wider: it's"])
sign(158,S,-4,["...watched from","then on."])
# A6 room test
fill((180,S,0),(199,S+7,24),"minecraft:dirt"); fill((180,S+8,0),(199,S+8,24),"minecraft:grass_block")
sign(189,S,-4,["A6 ROOMS","dig a 5x5 room:","caves in. Again","w/ log column:ok"])
# A7 sand + gravel
fill((210,S,0),(217,S+5,8),"minecraft:sand"); fill((219,S,0),(226,S+5,8),"minecraft:gravel")
sign(218,S,-4,["A7 SAND/GRAVEL","drop at once:","that's vanilla"])

# ---------- B: rope ----------
sign(240,S,-4,["B: ROPE","Kit chest here"])
chest(241,S,-4,[("tedphysics:rope",64),("tedphysics:rope",64),("tedphysics:rope",64),("tedphysics:plant_fiber",16),("minecraft:string",16),("minecraft:shears",1)])
# B1 fiber field
fill((244,S,0),(263,S,19),"minecraft:short_grass"); fill((244,S,20),(263,S,23),"minecraft:fern")
sign(253,S,-4,["B1 GRASS FIELD","break by hand","in Survival:","~1/3 drop fiber"])
# B2 cenote: 13x13, 60 deep, water at the bottom, a plank beam over it
fill((276,G-60,4),(288,G,16),"minecraft:air"); fill((276,G-62,4),(288,G-60,16),"minecraft:water")
fill((271,S,10),(281,S,10),"minecraft:oak_planks"); fill((271,G,10),(275,G,10),"minecraft:oak_planks")
sign(272,S,-4,["B2 CENOTE","60 deep. Rope:","under beam end,","or edge side"])
sign(282,S,3,["Look over edge,","right-click the","SIDE of edge","block w/ rope"],rot=8)

# ---------- C: lifts ----------
sign(300,S,-4,["C: LIFTS","prebuilt: ride","Sneak+RClick","crank = down"])
chest(301,S,-4,[("tedphysics:wooden_pulley",4),("tedphysics:stone_pulley",4),("tedphysics:iron_pulley",4),
                ("tedphysics:wooden_basket",4),("tedphysics:stone_basket",4),("tedphysics:iron_basket",4),
                ("tedphysics:wooden_crank",4),("tedphysics:stone_crank",4),("tedphysics:iron_crank",4),
                ("tedphysics:rope",64),("minecraft:oak_fence",64),("minecraft:oak_fence_gate",8),
                ("minecraft:oak_planks",64),("minecraft:chest",4),("minecraft:lead",4),("minecraft:wheat",16)])
def shaft(x0,z0,depth,size=5):
    fill((x0,G-depth+1,z0),(x0+size-1,G,z0+size-1),"minecraft:air")
def frame(cx,cz,top,w=3):
    for dx in (-w,w):
        fill((cx+dx,S,cz),(cx+dx,top-1,cz),"minecraft:oak_log")
    fill((cx-w,top,cz),(cx+w,top,cz),"minecraft:oak_log[axis=x]")
# C1 wooden, 22 deep. lift command: top block at y+, pulley under it, basket under pulley, 3x3 floor under basket, crank south of basket
for (cx,tier,depth,label) in [(312,"wood",22,"C1 WOOD LIFT"),(332,"stone",50,"C2 STONE LIFT"),(352,"iron",90,"C3 IRON LIFT")]:
    cz=10
    shaft(cx-2,cz-2,depth)
    top=S+3
    frame(cx,cz,top)
    c(f"tedphysics m lift {cx} {top} {cz} {tier} {tier} {tier} 0 1")
    c(f"item replace block {cx-1} {top-2} {cz} container.0 with minecraft:air")
    spd={"wood":"1.5","stone":"2.5","iron":"4"}[tier]
    sign(cx,S,-4,[label,f"{depth} deep",f"{spd} blocks/s","step on, crank"])
# C4 build your own
shaft(370,8,30); frame(372,10,S+3)
sign(372,S,-4,["C4 BUILD ONE","pulley under","beam, basket on","pulley, crank"])
sign(374,S,-4,["...on basket.","Fence it in.","Kit chest at C"])
# C5 too heavy
shaft(389,7,12,7); frame(392,10,S+3,4)
c(f"tedphysics m lift 392 {S+3} 10 wood wood wood 0 2")
c(f"item replace block 391 {S+1} 10 container.0 with minecraft:air")
sign(392,S,-4,["C5 TOO HEAVY","wood basket +","5x5 floor:","crank refuses"])
# sheep for riding tests
fill((300,S,2),(306,S,2),"minecraft:oak_fence"); fill((300,S,6),(306,S,6),"minecraft:oak_fence")
fill((300,S,2),(300,S,6),"minecraft:oak_fence"); fill((306,S,2),(306,S,6),"minecraft:oak_fence")
for i in range(3): c(f"summon minecraft:sheep {302+i} {S} 4")
c("kill @e[type=minecraft:armor_stand]")

# ---------- D: rails ----------
sign(405,S,-4,["D: RAILS","3 tracks south,","carts ready.","Kit chest here"])
chest(406,S,-4,[("tedphysics:wooden_rail",64),("tedphysics:stone_rail",64),("minecraft:rail",64),("minecraft:powered_rail",16),
                ("minecraft:redstone_block",8),("tedphysics:wooden_minecart",1),("tedphysics:stone_minecart",1),("minecraft:minecart",1)])
for (x,rail,label,cart) in [(410,"tedphysics:wooden_rail","WOOD RAIL 4/s","tedphysics:wooden_minecart"),
                            (414,"tedphysics:stone_rail","STONE RAIL 6/s","tedphysics:stone_minecart"),
                            (418,"minecraft:rail","IRON RAIL 8/s","minecraft:minecart")]:
    fill((x,S,0),(x,S,2),"minecraft:powered_rail[shape=north_south]")
    c(f"setblock {x+1} {S} 1 minecraft:lever[face=floor,facing=south]")
    fill((x,S,3),(x,S,90),f"{rail}[shape=north_south]")
    c(f"setblock {x} {S} 91 minecraft:oak_planks")
    sign(x,S,-2,[label,"get in, flip","the lever,","ride south"])
    c(f"summon {cart} {x}.5 {S}.1 1.5")
c("forceload remove all")
c("save-all flush")
c("sleep 5")
open('range.txt','w').write("\n".join(cmds)+"\n")
print(len(cmds))
