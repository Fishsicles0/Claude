"""Shared studio for the store's 3D pictures. Needs Blender as a Python module: uv pip install bpy pillow numpy (Python 3.13)."""
import bpy, math, sys, pathlib
from mathutils import Vector, Euler
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]/'store'))

def lin(c): return tuple((v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4) for v in (x/255 for x in c[:3]))
def hexc(h): return tuple(int(h[i:i+2], 16) for i in (1, 3, 5))

def studio(size=256, samples=48, pitch=14, dist=9.2, lens=85):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene; r = sc.render; r.engine = 'CYCLES'; c = sc.cycles; c.device = 'CPU'; c.samples = samples; c.use_denoising = True; c.max_bounces = 6; c.use_adaptive_sampling = True
    r.resolution_x = r.resolution_y = size; r.film_transparent = True; r.image_settings.file_format = 'PNG'; r.image_settings.color_mode = 'RGBA'; r.use_persistent_data = True
    sc.view_settings.view_transform = 'Standard'; sc.view_settings.look = 'None'
    w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; nt = w.node_tree; bg = nt.nodes['Background']
    # a soft studio: bright above, dark red-black below, so metal has something to reflect
    tc = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); ramp = nt.nodes.new('ShaderNodeValToRGB'); mp = nt.nodes.new('ShaderNodeMapRange'); mp.inputs[1].default_value = -1
    nt.links.new(tc.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], mp.inputs[0]); nt.links.new(mp.outputs[0], ramp.inputs[0]); nt.links.new(ramp.outputs[0], bg.inputs[0])
    e = ramp.color_ramp.elements; e[0].color = (.16, .09, .1, 1); e[1].color = (.95, .97, 1, 1); m = ramp.color_ramp.elements.new(.52); m.color = (.5, .47, .5, 1); bg.inputs[1].default_value = .95
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam; cam.data.lens = lens
    p = math.radians(pitch); cam.location = (0, -dist*math.cos(p), dist*math.sin(p)); cam.rotation_euler = (math.pi/2-p, 0, 0)
    def area(loc, power, s, col):
        l = bpy.data.lights.new('l', 'AREA'); l.energy = power; l.size = s; l.color = col; o = bpy.data.objects.new('l', l); o.location = loc; o.rotation_euler = (Vector((0, 0, 0))-Vector(loc)).to_track_quat('-Z', 'Y').to_euler(); sc.collection.objects.link(o)
    area((-3.6, -4.6, 4.6), 430, 2.2, (1, .97, .92)); area((4.6, -2.2, 1.2), 140, 3, (.8, .88, 1)); area((2.4, 4.4, 3.4), 420, 2, (1, .93, .9)); area((-4.2, 3, .4), 160, 2, (1, .8, .8))
    return sc

def mat(name='m', color=None, metal=0., rough=.42, glow=0., coat=.25, bevel=0.):
    """color = None: color, metal and glow come from the mesh, pixel by pixel"""
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; b = nt.nodes['Principled BSDF']; b.inputs['Roughness'].default_value = rough; b.inputs['Coat Weight'].default_value = coat; b.inputs['Coat Roughness'].default_value = .18
    if color is None:
        a = nt.nodes.new('ShaderNodeVertexColor'); a.layer_name = 'col'; nt.links.new(a.outputs[0], b.inputs['Base Color']); nt.links.new(a.outputs[0], b.inputs['Emission Color'])
        x = nt.nodes.new('ShaderNodeVertexColor'); x.layer_name = 'prop'; s = nt.nodes.new('ShaderNodeSeparateColor'); nt.links.new(x.outputs[0], s.inputs[0]); nt.links.new(s.outputs[0], b.inputs['Metallic']); nt.links.new(s.outputs[1], b.inputs['Emission Strength']); nt.links.new(s.outputs[2], b.inputs['Roughness'])
    else:
        b.inputs['Base Color'].default_value = lin(color)+(1,); b.inputs['Metallic'].default_value = metal
        if glow: b.inputs['Emission Color'].default_value = lin(color)+(1,); b.inputs['Emission Strength'].default_value = glow
    if bevel:
        bv = nt.nodes.new('ShaderNodeBevel'); bv.samples = 4; bv.inputs[0].default_value = bevel; nt.links.new(bv.outputs[0], b.inputs['Normal'])
    return m

def voxels(cells, u, origin=(0, 0, 0), material=None, name='v'):
    """cells: {(x, y, z): (rgb, metal, glow, rough)}; only faces you can see are built"""
    V, F, col, prop = [], [], [], []; idx = {}
    D = [((1,0,0),[(1,0,0),(1,1,0),(1,1,1),(1,0,1)]),((-1,0,0),[(0,1,0),(0,0,0),(0,0,1),(0,1,1)]),((0,1,0),[(1,1,0),(0,1,0),(0,1,1),(1,1,1)]),((0,-1,0),[(0,0,0),(1,0,0),(1,0,1),(0,0,1)]),((0,0,1),[(0,0,1),(1,0,1),(1,1,1),(0,1,1)]),((0,0,-1),[(0,1,0),(1,1,0),(1,0,0),(0,0,0)])]
    for (x, y, z), (c, me, gl, ro) in cells.items():
        for d, q in D:
            if (x+d[0], y+d[1], z+d[2]) in cells: continue
            f = []
            for a in q:
                k = (x+a[0], y+a[1], z+a[2])
                if k not in idx: idx[k] = len(V); V.append(tuple(k[i]*u+origin[i] for i in range(3)))
                f.append(idx[k])
            F.append(f); col += [lin(c)+(1,)]*4; prop += [(me, gl, ro, 1)]*4
    me = bpy.data.meshes.new(name); me.from_pydata(V, [], F)
    for n, data in (('col', col), ('prop', prop)):
        a = me.color_attributes.new(n, 'FLOAT_COLOR', 'CORNER'); a.data.foreach_set('color', [v for t in data for v in t])
    o = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(o); me.materials.append(material or mat(bevel=u*.16)); return o

def box(c, s, m, bevel=.03, rot=(0, 0, 0), parent=None, seg=3):
    bpy.ops.mesh.primitive_cube_add(size=1, location=c, rotation=rot); o = bpy.context.object; o.scale = s; bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel: b = o.modifiers.new('b', 'BEVEL'); b.width = bevel; b.segments = seg; b.limit_method = 'NONE'
    o.data.materials.append(m)
    if parent: o.parent = parent
    return o

def turn(objs, yaw, pitch=0, roll=0, loc=(0, 0, 0)):
    e = bpy.data.objects.new('e', None); bpy.context.scene.collection.objects.link(e)
    for o in objs:
        if not o.parent: o.parent = e
    e.rotation_euler = Euler((math.radians(pitch), math.radians(roll), math.radians(yaw))); e.location = loc; return e

def shoot(path): bpy.context.scene.render.filepath = str(path); bpy.ops.render.render(write_still=True)
def wipe():
    for o in list(bpy.data.objects):
        if o.type in ('MESH', 'EMPTY', 'CURVE'): bpy.data.objects.remove(o, do_unlink=True)
    for b in (bpy.data.meshes, bpy.data.materials, bpy.data.curves):
        for x in list(b):
            if not x.users: b.remove(x)
