"""Blender-only reproducible inventory icons of the shipped item models.

Run (headless):  blender --background --factory-startup --python art/models/inventory/render_icons.py
One item or a few: the same with  -- <id> <id> ...   (or BWR_ICON_ONLY=a,b), merged into inventory_icons.json.

Every item named in ICONS gets a flat 64 x 64 picture of its own inventory model (textures/item/inventory/<id>.png)
and a two-quad model that shows it (models/inventory/<id>.json). The game draws that in GUI slots only
(gui/client/InventoryModels): the held, dropped and placed meshes are untouched. Which items need one is measured,
not guessed: `python tools-count-inventory-quads.py` lists every item whose inventory model bakes to more than 64 quads.

The picture is the model in its own colours, as the game draws it: each material's texture (nearest texel, alpha as a
cutout) multiplied by its MTL colour, the fixed tint of the four pipe items, no lamps and no tone mapping (Standard
view), with the three-step face shading of a block in a slot (top light, one side mid, one side dark).
"""
import bpy, json, math, os, sys
from pathlib import Path
from mathutils import Matrix, Vector

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / 'mod/src/main/resources/assets/bwr'
SIZE = 64

# The icons of the first set keep their camera (from the south-east, above), so their outlines stay as players know them.
LEGACY_VIEW = '''ads_controller ads_relief_valve arabelle_condenser borate_charge bypass_steam_valve cavity_drain_port
circulating_water_pump core_spray_sparger generator_cooling_skid hp_turbine hpci_turbine hpcs_pump jet_pump lp_turbine
lpcs_pump main_oil_tank makeup_water_pump mechanical_draft_tower motor_feed_pump motor_operated_water_valve msiv
natural_draft_tower nuclear_generator rcic_twl recirculation_pump rhr_heat_exchanger rhr_pump rip_pump
screened_water_intake shaft_oil_pump slc_boron_tank slc_pump steam_stop_valve turbine_control_valve turbine_feed_pump
water_discharge_port water_outlet_chute'''.split()
# Every other icon is seen as its item model's own display.gui rotation shows it: the view the slot had before. The four
# suppression pool blocks at the end were in the first set, whose camera saw only their blank sides (the port faces north).
NEW = '''moisture_separator_reheater off_gas_holdup_bed steam_jet_air_ejector grid_tie lp_feedwater_heater
radwaste_filter_demineralizer hp_feedwater_heater spent_resin_tank radwaste_collector_tank oil_filter_housing rwcu_pump
radwaste_sample_tank car_pump hic_dewatering_station fission_gas_station rft_aux_oil_pump lube_oil_conditioner
rwcu_nonregenerative_heat_exchanger rwcu_filter_demineralizer rwcu_regenerative_heat_exchanger waste_drum_compactor rtg
containment_airlock high_integrity_container large_rtg containment_vault_door_4x4 rpv_bottom_drain_port
pipe_process_monitor lube_oil_pipe_monitor containment_vault_door containment_water_penetration
containment_steam_penetration containment_pass_through key_machine lube_oil_valve suppression_pool_drain waste_drum
control_rod_drive cavity_fill_port new_fuel_elevator recirculation_outlet recirculation_inlet crane_anchor
containment_power_penetration containment_data_penetration high_pressure_water_pipe pressurised_tube lube_oil_pipe
air_line fabrication_desk canal_gate_plug mercury_high_bay lps_high_bay hps_high_bay
suppression_pool_return suppression_pool_steam_inlet suppression_pool_suction suppression_pool_wall'''.split()
ICONS = LEGACY_VIEW + NEW
# An item model with no display.gui of its own was drawn square on, as a flat elevation; its icon stands as a block does
# (30, 225, 0) instead. The hanging lamps are seen from below, where the lens that tells the three apart is.
VIEW = {name: (-25, 225, 0) for name in ('mercury_high_bay', 'lps_high_bay', 'hps_high_bay')}
# The paint the item colour handler gives tint index 0 (gui/client/PipeColors): the icon has it painted in.
TINT = {'high_pressure_water_pipe': 0x5A9FCC, 'pressurised_tube': 0xE8A43B, 'lube_oil_pipe': 0x6F4A2E, 'air_line': 0xA9B4B8}
# Vanilla white concrete (the plain carrier texture of most materials) is not in this repository: its mean colour.
WHITE_CONCRETE = (0.812, 0.835, 0.839)


def linear(c):
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def load(name):
    return json.loads((ASSETS / 'models' / (name + '.json')).read_text())


def resolve(model, display=None, textures=None):
    """The geometry behind an item model, through its bwr parents: ('obj', path) or ('elements', list, textures), and its gui rotation."""
    display = display or model.get('display', {}).get('gui')
    textures = dict(model.get('textures', {}), **(textures or {}))
    parent = model.get('parent', '')
    if model.get('loader') == 'neoforge:obj':
        return ('obj', ASSETS / model['model'].split(':', 1)[1]), display
    if 'elements' in model:
        return ('elements', model['elements'], textures), display
    if parent.startswith('bwr:'):
        return resolve(load(parent[4:]), display, textures)
    raise SystemExit('no geometry behind ' + parent)


def texture_png(name):
    if not name.startswith('bwr:'):
        return None
    png = ASSETS / 'textures' / (name[4:] + '.png')
    return png if png.exists() else None


def read_obj(obj):
    """-> verts (Minecraft block units), faces, per-face uv lists (or None), per-face material name, materials {name: dict}."""
    lib = next((l.split()[1] for l in obj.read_text().splitlines() if l.startswith('mtllib ')), 'materials.mtl')
    materials, active = {}, None
    for line in (obj.parent / lib).read_text().splitlines():
        words = line.split()
        if not words: continue
        if words[0] == 'newmtl': active = words[1]; materials[active] = {'kd': (1, 1, 1), 'map': None, 'alpha': 1.0, 'tint': None}
        elif words[0] == 'Kd': materials[active]['kd'] = tuple(map(float, words[1:4]))
        elif words[0] == 'map_Kd': materials[active]['map'] = words[1]
        elif words[0] == 'd': materials[active]['alpha'] = float(words[1])
        elif words[0] == 'neoforge_TintIndex': materials[active]['tint'] = int(words[1])
    verts, uvs, faces, face_uvs, face_mats = [], [], [], [], []
    for line in obj.read_text().splitlines():
        words = line.split()
        if not words: continue
        if words[0] == 'v': verts.append(tuple(map(float, words[1:4])))
        elif words[0] == 'vt': uvs.append((float(words[1]), float(words[2])))
        elif words[0] == 'usemtl': active = words[1]
        elif words[0] == 'f':
            corners = [w.split('/') for w in words[1:]]
            faces.append([int(c[0]) - 1 for c in corners])
            face_uvs.append([uvs[int(c[1]) - 1] for c in corners] if all(len(c) > 1 and c[1] for c in corners) else None)
            face_mats.append(active)
    return verts, faces, face_uvs, face_mats, materials


# A cuboid element's faces as the game lays them out: corners top-left, bottom-left, bottom-right, top-right seen from outside.
def element_faces(a, b):
    (x1, y1, z1), (x2, y2, z2) = a, b
    return {
        'north': ([(x2, y2, z1), (x2, y1, z1), (x1, y1, z1), (x1, y2, z1)], (16 - x2, 16 - y2, 16 - x1, 16 - y1)),
        'south': ([(x1, y2, z2), (x1, y1, z2), (x2, y1, z2), (x2, y2, z2)], (x1, 16 - y2, x2, 16 - y1)),
        'west': ([(x1, y2, z1), (x1, y1, z1), (x1, y1, z2), (x1, y2, z2)], (z1, 16 - y2, z2, 16 - y1)),
        'east': ([(x2, y2, z2), (x2, y1, z2), (x2, y1, z1), (x2, y2, z1)], (16 - z2, 16 - y2, 16 - z1, 16 - y1)),
        'up': ([(x1, y2, z1), (x1, y2, z2), (x2, y2, z2), (x2, y2, z1)], (x1, z1, x2, z2)),
        'down': ([(x1, y1, z2), (x1, y1, z1), (x2, y1, z1), (x2, y1, z2)], (x1, 16 - z2, x2, 16 - z1)),
    }


def read_elements(elements, textures):
    verts, faces, face_uvs, face_mats, materials = [], [], [], [], {}
    for element in elements:
        if 'rotation' in element: raise SystemExit('rotated elements are not handled')
        for side, (corners, auto) in element_faces(element['from'], element['to']).items():
            face = element.get('faces', {}).get(side)
            if face is None: continue
            name = face['texture']
            while name.startswith('#'): name = textures[name[1:]]
            materials.setdefault(name, {'kd': (1, 1, 1), 'map': name, 'alpha': 1.0, 'tint': None})
            u1, v1, u2, v2 = face.get('uv', auto)
            faces.append(list(range(len(verts), len(verts) + 4)))
            verts += [(x / 16, y / 16, z / 16) for x, y, z in corners]
            face_uvs.append([(u1 / 16, 1 - v1 / 16), (u1 / 16, 1 - v2 / 16), (u2 / 16, 1 - v2 / 16), (u2 / 16, 1 - v1 / 16)])
            face_mats.append(name)
    return verts, faces, face_uvs, face_mats, materials


def material(item, name, spec, light):
    """Texture x colour x face shade, emitted as is (no lamps): what the game's item lighting makes of it."""
    mat = bpy.data.materials.new(item + ' ' + name); mat.use_nodes = True
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    nodes.clear()
    colour = list(spec['kd'])
    if spec['map'] == 'minecraft:block/white_concrete': colour = [c * w for c, w in zip(colour, WHITE_CONCRETE)]
    if spec['tint'] == 0 and item in TINT:
        colour = [c * ((TINT[item] >> shift) & 255) / 255 for c, shift in zip(colour, (16, 8, 0))]
    base = nodes.new('ShaderNodeRGB'); base.outputs[0].default_value = (*map(linear, colour), 1)
    out_colour, alpha = base.outputs[0], None
    png = texture_png(spec['map']) if spec['map'] else None
    if png:
        tex = nodes.new('ShaderNodeTexImage'); tex.image = bpy.data.images.load(str(png), check_existing=True)
        tex.interpolation = 'Closest'
        mix = nodes.new('ShaderNodeMix'); mix.data_type = 'RGBA'; mix.blend_type = 'MULTIPLY'; mix.inputs[0].default_value = 1
        links.new(tex.outputs['Color'], mix.inputs[6]); links.new(base.outputs[0], mix.inputs[7])
        out_colour = mix.outputs[2]
        cut = nodes.new('ShaderNodeMath'); cut.operation = 'GREATER_THAN'; cut.inputs[1].default_value = 0.5
        links.new(tex.outputs['Alpha'], cut.inputs[0]); alpha = cut.outputs[0]
    # 0.5 on a face turned away from the light, 1.0 on one turned to it, as display values (hence the 2.2).
    geometry = nodes.new('ShaderNodeNewGeometry')
    dot = nodes.new('ShaderNodeVectorMath'); dot.operation = 'DOT_PRODUCT'; dot.inputs[1].default_value = light
    links.new(geometry.outputs['Normal'], dot.inputs[0])
    ramp = nodes.new('ShaderNodeMapRange'); ramp.clamp = True
    for index, value in ((1, 0.0), (2, 1.0), (3, 0.5), (4, 1.0)): ramp.inputs[index].default_value = value
    links.new(dot.outputs['Value'], ramp.inputs[0])
    gamma = nodes.new('ShaderNodeMath'); gamma.operation = 'POWER'; gamma.inputs[1].default_value = 2.2
    links.new(ramp.outputs[0], gamma.inputs[0])
    shade = nodes.new('ShaderNodeVectorMath'); shade.operation = 'SCALE'
    links.new(out_colour, shade.inputs[0]); links.new(gamma.outputs[0], shade.inputs['Scale'])
    emit = nodes.new('ShaderNodeEmission'); links.new(shade.outputs[0], emit.inputs['Color'])
    surface = emit.outputs[0]
    if alpha is not None or spec['alpha'] < 1:
        clear = nodes.new('ShaderNodeBsdfTransparent'); blend = nodes.new('ShaderNodeMixShader')
        if alpha is not None and spec['alpha'] < 1:
            scale = nodes.new('ShaderNodeMath'); scale.operation = 'MULTIPLY'; scale.inputs[1].default_value = spec['alpha']
            links.new(alpha, scale.inputs[0]); alpha = scale.outputs[0]
        if alpha is not None: links.new(alpha, blend.inputs[0])
        else: blend.inputs[0].default_value = spec['alpha']
        links.new(clear.outputs[0], blend.inputs[1]); links.new(emit.outputs[0], blend.inputs[2])
        surface = blend.outputs[0]
    links.new(surface, nodes.new('ShaderNodeOutputMaterial').inputs['Surface'])
    return mat


def to_blender(v):
    return Vector((v[0], -v[2], v[1]))


def view_axes(item, display):
    """Screen right, screen up and towards-the-viewer, in Blender axes."""
    if item in LEGACY_VIEW:
        toward = Vector((1.7, -2.2, 1.6)).normalized()
        right = toward.cross(Vector((0, 0, 1))).normalized() * -1
        return right, toward.cross(right).normalized(), toward
    rx, ry, rz = (math.radians(a) for a in VIEW.get(item) or (display or {}).get('rotation', (30, 225, 0)))
    turn = Matrix.Rotation(rx, 3, 'X') @ Matrix.Rotation(ry, 3, 'Y') @ Matrix.Rotation(rz, 3, 'Z')
    back = turn.transposed()  # slot axes -> model axes
    return tuple(to_blender(back @ Vector(axis)) for axis in ((1, 0, 0), (0, 1, 0), (0, 0, 1)))


def render(item):
    geometry, display = resolve(load('item/' + item))
    data = read_obj(geometry[1]) if geometry[0] == 'obj' else read_elements(geometry[1], geometry[2])
    verts, faces, face_uvs, face_mats, materials = data
    verts = [to_blender(v) for v in verts]
    right, up, toward = view_axes(item, display)
    # The light of a slot: from above, a little from the viewer's left and front.
    flat = Vector((toward.x, toward.y, 0)).normalized()
    side = Vector((right.x, right.y, 0)).normalized()
    light = (Vector((0, 0, 1)) - side * 0.45 + flat * 0.25).normalized()

    scene = bpy.data.scenes.new('Inventory | ' + item)
    mesh = bpy.data.meshes.new(item); mesh.from_pydata(verts, [], faces); mesh.update()
    model = bpy.data.objects.new(item, mesh); scene.collection.objects.link(model)
    used = sorted(set(face_mats)); slot = {name: i for i, name in enumerate(used)}
    for name in used: mesh.materials.append(material(item, name, materials[name], light))
    layer = mesh.uv_layers.new(name='UVMap')
    for poly, name, corners in zip(mesh.polygons, face_mats, face_uvs):
        poly.material_index = slot[name]
        if corners:
            for loop, uv in zip(poly.loop_indices, corners): layer.data[loop].uv = uv

    low = Vector([min(v[a] for v in verts) for a in range(3)])
    high = Vector([max(v[a] for v in verts) for a in range(3)])
    span = max(high - low)
    across = [v.dot(right) for v in verts]; along = [v.dot(up) for v in verts]; deep = [v.dot(toward) for v in verts]
    centre = right * (min(across) + max(across)) / 2 + up * (min(along) + max(along)) / 2 + toward * (min(deep) + max(deep)) / 2
    cam = bpy.data.cameras.new(item + ' camera'); cam.type = 'ORTHO'
    cam.ortho_scale = max(max(across) - min(across), max(along) - min(along)) * 1.06
    cam.clip_start = 0.01 * span; cam.clip_end = 20 * span
    camera = bpy.data.objects.new(cam.name, cam); scene.collection.objects.link(camera); scene.camera = camera
    turn = Matrix((right, up, toward)).transposed().to_4x4()
    camera.matrix_world = Matrix.Translation(centre + toward * 5 * span) @ turn

    for engine in ('BLENDER_EEVEE', 'BLENDER_EEVEE_NEXT'):
        try: scene.render.engine = engine; break
        except TypeError: pass
    scene.view_settings.view_transform = 'Standard'; scene.view_settings.look = 'None'
    scene.render.film_transparent = True; scene.render.filter_size = 1.0
    scene.render.resolution_x = scene.render.resolution_y = SIZE; scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = 'PNG'; scene.render.image_settings.color_mode = 'RGBA'
    texture = ASSETS / 'textures/item/inventory' / (item + '.png'); texture.parent.mkdir(parents=True, exist_ok=True)
    scene.render.filepath = str(texture)
    bpy.ops.render.render(write_still=True, scene=scene.name)
    gui = {'gui_light': 'front', 'ambientocclusion': False,
           'textures': {'icon': 'bwr:item/inventory/' + item, 'particle': 'bwr:item/inventory/' + item},
           'elements': [{'from': [0, 0, 8], 'to': [16, 16, 8], 'shade': False, 'faces': {
               'north': {'uv': [16, 0, 0, 16], 'texture': '#icon'}, 'south': {'uv': [0, 0, 16, 16], 'texture': '#icon'}}}]}
    path = ASSETS / 'models/inventory' / (item + '.json'); path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(gui, indent=2) + '\n', newline='\n')
    # The background process owns these transient scenes, not the user's live session.
    for ob in list(scene.objects): bpy.data.objects.remove(ob, do_unlink=True)
    bpy.data.scenes.remove(scene)
    print('BWR INVENTORY ICON:', item, len(faces), 'faces', flush=True)


def main():
    only = [n for n in os.environ.get('BWR_ICON_ONLY', '').split(',') if n]
    only += sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    unknown = [n for n in only if n not in ICONS]
    if unknown: raise SystemExit('not in ICONS: ' + ', '.join(unknown))
    for item in only or ICONS: render(item)
    listed = set(json.loads((ASSETS / 'inventory_icons.json').read_text())) | set(only) if only else set(ICONS)
    (ASSETS / 'inventory_icons.json').write_text(json.dumps(sorted(listed), indent=2) + '\n', newline='\n')


if __name__ == '__main__': main()
