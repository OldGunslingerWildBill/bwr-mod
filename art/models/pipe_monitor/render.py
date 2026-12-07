"""Render media/pipe-monitor-model.png from the exported JSON mesh: blender --background --python art/models/pipe_monitor/render.py"""
import bpy, json, math, sys
from pathlib import Path
from mathutils import Vector
OUT = Path(__file__).resolve().parent
data = json.loads((OUT / 'pipe_process_monitor.json').read_text())
bpy.ops.wm.read_factory_settings(use_empty=True)
mats = {}
by_mat = {}
for f in data['faces']:
    by_mat.setdefault(f['material'], []).append(f)
for name, faces in by_mat.items():
    vs, fs = [], []
    for f in faces:
        i = len(vs)
        for p in f['vertices']:
            vs.append(Vector((p[0], -p[2], p[1])))   # game (x,y,z) -> blender (x,-z,y)
        fs.append((i, i + 1, i + 2))
    me = bpy.data.meshes.new(name); me.from_pydata(vs, [], fs); me.update()
    o = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(o)
    m = bpy.data.materials.new(name); m.use_nodes = True
    c = data['materials'][name]['color']
    b = m.node_tree.nodes['Principled BSDF']
    lin = lambda x: x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4
    b.inputs['Base Color'].default_value = (lin(c[0]), lin(c[1]), lin(c[2]), 1)
    b.inputs['Roughness'].default_value = .4
    if 'lamp alarm' in name or 'lamp ok' in name:
        b.inputs['Emission Color'].default_value = (lin(c[0]), lin(c[1]), lin(c[2]), 1); b.inputs['Emission Strength'].default_value = 1.0
    me.materials.append(m)
    for p in me.polygons: p.use_smooth = False
sc = bpy.context.scene
sc.render.engine = 'BLENDER_EEVEE'
sc.render.resolution_x, sc.render.resolution_y = 1400, 1000
w = bpy.data.worlds.new('w'); w.use_nodes = True; w.node_tree.nodes['Background'].inputs[0].default_value = (.55, .6, .65, 1); w.node_tree.nodes['Background'].inputs[1].default_value = .35
sc.world = w
cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam
cam.data.lens = 110
cam.location = Vector((.5, -.5, .5)) + Vector((1.9, 2.5, 1.5)) * 1.7
d = Vector((.5, -.5, .55)) - cam.location
cam.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler()
for loc, e in (((3, 2, 4), 4.5), ((-3, 3, 2), 1.5)):
    l = bpy.data.objects.new('l', bpy.data.lights.new('l', 'SUN')); l.data.energy = e; l.rotation_euler = (math.radians(50), 0, math.radians(30 if e > 2 else 200)); sc.collection.objects.link(l)
sc.render.filepath = str(OUT.parent.parent.parent / 'media' / 'pipe-monitor-model.png')
bpy.ops.render.render(write_still=True)
