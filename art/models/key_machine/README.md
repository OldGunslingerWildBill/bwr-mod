# Key Machine (`bwr:key_machine`) and the key icons

A bench-top key duplicator on a one-block footprint, and the two key item icons.

    blender --background --factory-startup --python art/models/key_machine/build_models.py -- --preview
    python tools-export-key-machine.py            (--check verifies the exported files without writing)
    python art/models/key_machine/make_key_icons.py

`build_models.py` writes `key_machine.json` (the mesh) and `key_machine.blend` (the scene), and with `--preview`
the renders in `previews/` (beauty, front, top, back; Cycles). `tools-export-key-machine.py` turns the mesh into
`assets/bwr/models/block/key_machine/body.json`, `body.obj` and `materials.mtl`. It writes no blockstate, item model
or loot table.

## The model

1,640 triangles, 12 flat-coloured materials on `minecraft:block/white_concrete` (no texture of its own; the particle
texture is `minecraft:block/iron_block`). One unit is one block. Bounds: x 0.06..0.94, y 0..0.46, z 0.04..0.90.

**The front faces north** (low Z): model it with `facing=north` unrotated, east `y: 90`, south `y: 180`, west `y: 270`.

Parts, front to back:
- on/off switch on the base's front: a black plate with a red rocker and a green lamp;
- the lever with a black ball knob, which moves the carriage;
- the carriage on a round bar between two supports, with two vises (steel jaws, a black wing screw each). The vise on
  the west side, under the tracer, holds the cut pattern key; the one on the east side, under the cutter, holds the
  blank. Both keys are brass;
- the spindle on a column: the steel cutter wheel under a yellow guard, the tracer (guide) finger on an arm beside it,
  and a wire deburring brush on the spindle's other end;
- a chip tray under the cutter with brass swarf in it;
- the motor at the back on a cradle, with a terminal box, and a belt guard on the east side from the motor shaft to
  the spindle;
- the cast base (blue-grey enamel) on a dark plinth.

Nothing moves: the model is one static mesh. The names in `key_machine.json` ("cutter wheel", "lever", ...) are there
if a later version wants to split a part off for animation.

## Icons

`textures/item/key_blank.png` (an uncut brass blank) and `textures/item/panel_key_cut.png` (the same key with its
bitting cut), 16x16, drawn by `make_key_icons.py`. The mod's `panel_key` item has no icon of its own (its model uses
`minecraft:item/gold_nugget`), so these follow the other 16x16 item icons: flat colours, a dark outline, lit from the
upper left.

## Sources

No photo or drawing was copied, and none is in the repo. The layout is the common one of bench key duplicators
(motor behind, belt-driven spindle with the cutter and a brush, tracer beside the cutter, two vises on a carriage with
a lever), from general knowledge of such machines; searches for "key cutting machine" and "key duplicator" were for
that layout only. It carries no maker's name, logo or model number.
