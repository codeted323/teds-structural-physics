# Generates the command script that builds "TedPhysics Lift Lab" on the test server (flat: grass top y=40).
G=40; S=41
cmds=[]
def c(x): cmds.append(x)
def sign(x,y,z,lines,rot=8,wall=None):
    msgs=",".join("'\"%s\"'"%l.replace('"','').replace("'","") for l in (lines+["","","",""])[:4])
    block=f"oak_wall_sign[facing={wall}]" if wall else f"oak_sign[rotation={rot}]"
    c(f"setblock {x} {y} {z} {block}{{front_text:{{messages:[{msgs}]}}}}")
def chest(x,y,z,items,facing="north"):
    parts=[f'{{Slot:{i}b,id:"{iid}",count:{n}}}' for i,(iid,n) in enumerate(items)]
    c(f"setblock {x} {y} {z} chest[facing={facing}]{{Items:[{','.join(parts)}]}}")
def fill(a,b,block): c(f"fill {a[0]} {a[1]} {a[2]} {b[0]} {b[1]} {b[2]} {block}")
def shaft(cx,cz,depth,size=5):
    h=size//2
    fill((cx-h,G-depth+1,cz-h),(cx+h,G,cz+h),"minecraft:air")
def frame(cx,cz,top,w=3):
    for dx in (-w,w): fill((cx+dx,S,cz),(cx+dx,top-1,cz),"minecraft:oak_log")
    fill((cx-w,top,cz),(cx+w,top,cz),"minecraft:oak_log[axis=x]")
def fence_ring(cx,cz,y,gate_side="north"):
    # fence around a 3x3 floor at height y (standing level), with a gate on the north side
    for dx in range(-1,2):
        for dz in range(-1,2):
            if abs(dx)==1 or abs(dz)==1:
                if (dx,dz)==(0,-1): c(f"setblock {cx+dx} {y} {cz+dz} minecraft:oak_fence_gate[facing=north]")
                elif (dx,dz)==(0,1): pass  # crank side stays open
                else: c(f"setblock {cx+dx} {y} {cz+dz} minecraft:oak_fence")

c("forceload add -16 -32 140 40")
c("sleep 12")
for g in ["doDaylightCycle false","doWeatherCycle false","doMobSpawning false","keepInventory true","doInsomnia false",
          "doPatrolSpawning false","doTraderSpawning false","fallDamage false"]:
    c(f"gamerule {g}")
c("time set 6000"); c("weather clear"); c("difficulty peaceful")
c(f"setworldspawn 0 {S} -6")
fill((-4,G,-7),(120,G,-5),"minecraft:dirt_path")
sign(0,S,-10,["TED'S LIFT LAB","walk east (+X)","stations L1-L5","fall damage off"],rot=0)
sign(2,S,-10,["/gamemode","creative to fly","or build fast"],rot=0)
chest(4,S,-9,[("tedphysics:wooden_pulley",4),("tedphysics:stone_pulley",4),("tedphysics:iron_pulley",4),
              ("tedphysics:wooden_basket",4),("tedphysics:stone_basket",4),("tedphysics:iron_basket",4),
              ("tedphysics:wooden_crank",4),("tedphysics:stone_crank",4),("tedphysics:iron_crank",4),
              ("tedphysics:rope",64),("tedphysics:rope",64),("minecraft:oak_planks",64),("minecraft:oak_fence",64),
              ("minecraft:oak_fence_gate",8),("minecraft:chest",4),("minecraft:lead",4),("minecraft:wheat",16),
              ("minecraft:oak_log",32),("minecraft:ladder",32),("minecraft:cooked_beef",16)],facing="south")
sign(5,S,-9,["KIT CHEST","every tier of","pulley, basket,","crank + rope"],rot=0)

top=S+3
# L1: ride. wooden lift, fenced 3x3 floor, 30 deep, sheep pen beside it
x=14; z=4
shaft(x,z,30); frame(x,z,top)
c(f"tedphysics m lift {x} {top} {z} wood wood wood 0 1")
c(f"item replace block {x-1} {top-2} {z} container.0 with minecraft:air")
fill((x+5,S,z-3),(x+9,S,z-3),"minecraft:oak_fence"); fill((x+5,S,z+3),(x+9,S,z+3),"minecraft:oak_fence")
fill((x+5,S,z-3),(x+5,S,z+3),"minecraft:oak_fence"); fill((x+9,S,z-3),(x+9,S,z+3),"minecraft:oak_fence")
for i in range(3): c(f"summon minecraft:sheep {x+6+i} {S} {z}")
sign(x,S,-4,["L1 RIDE","wood lift, 30","deep. Watch the","crank highlight"])
sign(x+2,S,-4,["stop mid-way,","land, ride up,","save+quit while","moving"])
sign(x+7,S,-4,["SHEEP PEN","lead one on","with wheat"])

# L2: carriage resting on a fence post part-way down; break the post
x=34; z=4
shaft(x,z,30); frame(x,z,top)
c(f"tedphysics m lift {x} {top} {z} wood wood wood 10 1")
c(f"item replace block {x-1} {top-12} {z} container.0 with minecraft:air")
c(f"setblock {x+1} {top-14} {z+1} minecraft:oak_fence")
fill((x-2,top-13,z),(x-2,G,z),"minecraft:ladder[facing=east]")
sign(x,S,-4,["L2 FENCE POST","carriage rests","on a fence 12","down. Break it"])
sign(x+2,S,-4,["ladder on the","west wall. It","should stay on","its rope"])

# L3: swap parts in place
x=54; z=4
shaft(x,z,80); frame(x,z,top)
c(f"tedphysics m lift {x} {top} {z} wood wood wood 0 1")
c(f"item replace block {x-1} {top-2} {z} container.0 with minecraft:air")
chest(x+4,S,-3,[("tedphysics:stone_basket",2),("tedphysics:iron_basket",2),("tedphysics:stone_pulley",2),
                 ("tedphysics:iron_pulley",2),("tedphysics:stone_crank",2),("tedphysics:iron_crank",2)],facing="north")
sign(x,S,-4,["L3 SWAP PARTS","right-click the","basket, pulley,","crank w/ better"])
sign(x+2,S,-4,["tier: swaps in","place. 80 deep:","wood pulley","stops at 24"])

# L4: build your own, landing floor waiting at the bottom
x=74; z=4
shaft(x,z,20); frame(x,z,top)
fill((x-1,G-19,z-1),(x+1,G-19,z+1),"minecraft:oak_planks")
sign(x,S,-4,["L4 BUILD ONE","pulley under the","beam, basket on","the pulley"])
sign(x+2,S,-4,["crank on basket","floor from its","plank. Landing","floor at bottom"])

# L5: carriage built from blocks the mod didn't see placed (re-attach)
x=94; z=4
shaft(x,z,20); frame(x,z,top)
c(f"tedphysics m lift {x} {top} {z} wood wood wood 0 1")
c(f"item replace block {x-1} {top-2} {z} container.0 with minecraft:air")
c(f"setblock {x-2} {top-3} {z} minecraft:spruce_planks")
c(f"setblock {x+2} {top-3} {z} minecraft:spruce_planks")
sign(x,S,-4,["L5 RE-ATTACH","2 spruce planks","were added w/o","a player. They"])
sign(x+2,S,-4,["should still","ride along"])
c("kill @e[type=minecraft:armor_stand]")
c("forceload remove all")
c("save-all flush")
c("sleep 5")
open('lab.txt','w').write("\n".join(cmds)+"\n")
print(len(cmds))
