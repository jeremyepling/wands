# Build a dry, level test lane east of the lodge in the disposable world.
fill 20 -61 12 29 -61 26 minecraft:smooth_stone
fill 20 -60 12 29 -54 26 minecraft:air
fill 20 -60 17 29 -54 17 minecraft:bricks
fill 21 -61 13 23 -61 16 minecraft:emerald_block
fill 21 -61 18 23 -61 24 minecraft:yellow_terracotta
setblock 25 -60 20 minecraft:chest[facing=south]
setblock 27 -60 20 minecraft:crafting_table
setblock 29 -60 20 minecraft:dirt
execute if block 22 -59 17 minecraft:bricks if block 25 -60 20 minecraft:chest if block 27 -60 20 minecraft:crafting_table if block 29 -60 20 minecraft:dirt run say Architect's Camera Survival lane ready.
