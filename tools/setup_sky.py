"""The setup's sky, in 3D: clouds, moon, bell and stones of res/drawable-nodpi/setup_*.webp.

Needs Blender's Python module (`pip install bpy`, 5.3) and two ExtraBold (800)
fonts: one with Hangul and Latin (an 800 instance of res/font/rapfi_sans.ttf)
and one with the characters of «你好» (Noto Sans SC).

    python tools/setup_sky.py <1|2|3> <objects|stones> <out.png> <korean.ttf> <chinese.ttf>

1 welcome, 2 language, 3 notifications. The picture is the top 480 x 500 units
of a page 390 wide and 844 high, at three pixels to the unit, on a clear
background. «objects» becomes setup_sky_*.webp (quality 90); each
setup_stone_*.webp is a 32-unit square cut around one stone of «stones».
The gradient, its glow and the board's lines are drawn by SetupSky.kt.
"""
import bpy,bmesh,math,sys
from mathutils import Vector,Matrix,Euler
from mathutils.bvhtree import BVHTree
i=int(sys.argv[1]); STONES=sys.argv[2]=='stones'; OUT=sys.argv[3]; FONT_KO,FONT_ZH=(sys.argv[4:6]+['',''])[:2]
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene; col=sc.collection
def rgb(h,a=1):
    h=h.lstrip('#'); v=[int(h[i:i+2],16)/255 for i in(0,2,4)]
    return tuple((c/12.92 if c<=.04045 else ((c+.055)/1.055)**2.4) for c in v)+(a,)
def mat(c,rough=.3,sss=0,coat=0,emit=0,metal=0,spec=.5,sheen=0):
    m=bpy.data.materials.new('m'); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=rgb(c); b.inputs['Roughness'].default_value=rough; b.inputs['Metallic'].default_value=metal
    b.inputs['Subsurface Weight'].default_value=sss; b.inputs['Subsurface Radius'].default_value=(.35,.3,.3); b.inputs['Subsurface Scale'].default_value=.5
    b.inputs['Coat Weight'].default_value=coat; b.inputs['Coat Roughness'].default_value=.22; b.inputs['Specular IOR Level'].default_value=spec
    b.inputs['Sheen Weight'].default_value=sheen
    if emit: b.inputs['Emission Color'].default_value=rgb(c); b.inputs['Emission Strength'].default_value=emit
    return m
def add(me,m,smooth=True,M=None):
    o=bpy.data.objects.new('o',me); col.objects.link(o); me.materials.clear(); me.materials.append(m)
    if smooth:
        for p in me.polygons: p.use_smooth=True
    if M is not None: o.matrix_world=M
    return o
def ball(p,r,m,rot=(0,0,0)):
    rr=r if isinstance(r,tuple) else (r,)*3
    bm=bmesh.new(); bmesh.ops.create_uvsphere(bm,u_segments=128,v_segments=64,radius=1)
    me=bpy.data.meshes.new('b'); bm.to_mesh(me); bm.free()
    return add(me,m,True,Matrix.Translation(p)@Euler([math.radians(a) for a in rot]).to_matrix().to_4x4()@Matrix.Diagonal((*rr,1)))
def tube(pts,r,m,cyc=False,M=None):
    cu=bpy.data.curves.new('t','CURVE'); cu.dimensions='3D'; cu.bevel_depth=r; cu.bevel_resolution=8; cu.use_fill_caps=True
    sp=cu.splines.new('POLY'); sp.points.add(len(pts)-1)
    for i,p in enumerate(pts): sp.points[i].co=(*p,1)
    sp.use_cyclic_u=cyc; o=bpy.data.objects.new('t',cu); col.objects.link(o); cu.materials.append(m)
    if M is not None: o.matrix_world=M
    if not cyc:
        for p in(pts[0],pts[-1]): ball((M@Vector(p)) if M is not None else Vector(p),r,m)
    return o
def text(t,size,m,M,surf=None,lift=.022,depth=.03):
    f=FONT_KO if ord(t[0])<0x3000 or ord(t[0])>=0xac00 else None
    bms=[]; x=0; objs=[]
    for run in([t] if f else list(t)):
        fn=f or FONT_ZH
        cu=bpy.data.curves.new('T','FONT'); cu.body=run; cu.font=FONT.setdefault(fn,bpy.data.fonts.load(fn)); cu.size=size; cu.resolution_u=6
        cu.extrude=depth; cu.bevel_depth=.006 if not surf else .004; cu.bevel_resolution=3; cu.space_character=.96 if f else 1
        o=bpy.data.objects.new('T',cu); col.objects.link(o); bpy.context.view_layer.update()
        me=bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get())); bpy.data.objects.remove(o)
        xs=[v.co.x for v in me.vertices]; a,b=min(xs),max(xs)
        for v in me.vertices: v.co.x+=x-(a if x==0 and f else 0)
        x+= size*.88 if not f else b-a; objs.append(me)
    bm=bmesh.new()
    for me in objs: bm.from_mesh(me)
    xs=[v.co.x for v in bm.verts]; ys=[v.co.y for v in bm.verts]; cx,cy=(min(xs)+max(xs))/2,(min(ys)+max(ys))/2
    for v in bm.verts: v.co.x-=cx; v.co.y-=cy
    if surf:
        bmesh.ops.triangulate(bm,faces=bm.faces)
        for _ in range(4):
            es=[e for e in bm.edges if e.calc_length()>.07]
            if not es: break
            bmesh.ops.subdivide_edges(bm,edges=es,cuts=1); bmesh.ops.triangulate(bm,faces=bm.faces)
        for v in bm.verts: v.co.z=surf(v.co.x,v.co.y)+(v.co.z+lift-depth)
    me=bpy.data.meshes.new('T'); bm.to_mesh(me); bm.free(); return add(me,m,False,M)
def bell(p,s,m,m2,tilt=8):
    prof=[(0,1.02),(.16,1.0),(.34,.93),(.5,.78),(.58,.58),(.62,.3),(.66,.0),(.74,-.22),(.86,-.38),(.93,-.47),(.94,-.55),(.88,-.6),(.78,-.58),(.6,-.5),(0,-.42)]
    # catmull-rom
    P=[]
    for i in range(len(prof)-1):
        p0,p1,p2,p3=prof[max(0,i-1)],prof[i],prof[i+1],prof[min(len(prof)-1,i+2)]
        for k in range(8):
            t=k/8; P.append(tuple(.5*((2*p1[j])+(-p0[j]+p2[j])*t+(2*p0[j]-5*p1[j]+4*p2[j]-p3[j])*t*t+(-p0[j]+3*p1[j]-3*p2[j]+p3[j])*t**3) for j in(0,1)))
    P.append(prof[-1]); n=96; V=[];F=[]
    for r,z in P:
        for k in range(n): a=2*math.pi*k/n; V.append((max(r,0)*math.cos(a),max(r,0)*math.sin(a),z))
    for i in range(len(P)-1):
        for k in range(n): F.append((i*n+k,(i+1)*n+k,(i+1)*n+(k+1)%n,i*n+(k+1)%n))
    me=bpy.data.meshes.new('bell'); me.from_pydata(V,[],F); me.update()
    M=Matrix.Translation(p)@Matrix.Rotation(math.radians(tilt),4,'Y')@Matrix.Rotation(math.radians(-6),4,'X')@Matrix.Scale(s,4)
    add(me,m,True,M); ball(M@Vector((0,0,-.64)),s*.2,m2)
    tube([(.17*math.cos(a),0,1.13+.17*math.sin(a)) for a in [2*math.pi*k/48 for k in range(48)]],.065,m,True,M)
def area(p,t,sx,e,c='#FFFFFF',sy=None):
    l=bpy.data.lights.new('a','AREA'); l.shape='RECTANGLE'; l.size=sx; l.size_y=sy or sx; l.energy=e; l.color=rgb(c)[:3]
    o=bpy.data.objects.new('a',l); col.objects.link(o); o.location=p; o.rotation_euler=(Vector(t)-Vector(p)).to_track_quat('-Z','Y').to_euler(); o.visible_camera=False
def cam(elev,zt,zoom=1):
    c=bpy.data.cameras.new('c'); o=bpy.data.objects.new('c',c); col.objects.link(o); D=30; e=math.radians(elev)
    o.location=(0,-D*math.cos(e),zt+D*math.sin(e)); o.rotation_euler=(math.pi/2-e,0,0)
    c.sensor_fit='VERTICAL'; c.angle=2*math.atan(4.22/zoom/D); c.clip_end=200; sc.camera=o
def world(c,s):
    w=bpy.data.worlds.new('w'); sc.world=w; w.use_nodes=True; b=w.node_tree.nodes['Background']; b.inputs[0].default_value=rgb(c); b.inputs[1].default_value=s
def cloud(x,y,z,s,m):
    bm=bmesh.new()
    for a,b,c,r in((-.86,0,-.16,.36),(-.42,0,.12,.52),(.18,.02,.2,.46),(.62,0,-.02,.42),(.98,0,-.2,.3),(-.1,-.1,-.16,.44),(-.5,-.08,-.2,.38),(.42,-.08,-.18,.38)):
        bmesh.ops.create_uvsphere(bm,u_segments=40,v_segments=24,radius=r,matrix=Matrix.Translation((a,b,c)))
    me=bpy.data.meshes.new('cl'); bm.to_mesh(me); bm.free(); o=add(me,m,True,Matrix.Translation((x,y,z))@Matrix.Scale(s,4))
    q=o.modifiers.new('r','REMESH'); q.mode='VOXEL'; q.voxel_size=.03; q.use_smooth_shade=True
    q=o.modifiers.new('s','SMOOTH'); q.factor=.5; q.iterations=22
    bpy.context.view_layer.update(); dg=bpy.context.evaluated_depsgraph_get(); t=BVHTree.FromObject(o,dg)
    def surf(u,v):
        h=t.ray_cast(Vector((u/s,-5,v/s)),Vector((0,1,0)))[0]; return -h.y*s if h else 0
    return surf
UP=Matrix.Rotation(math.radians(90),4,'X')   # local xy -> world xz, +z local -> -y (towards camera)
LT=mat('#FFFFFF',.4,0,.1,emit=.22)
INK=mat('#2A3152',.95,0,0,spec=.1)
FONT={}

world('#F1F2FF',.9); cam(0,0)
area((-7,-9,10),(0,0,1.5),7,900,'#FFF1F4'); area((9,-5,3),(0,0,1.5),7,330,'#BFC8FF'); area((3,8,8),(0,0,2),5,600,'#FFE3F0')
W=mat('#FDFCFE',.6,.5); PW=mat('#FFFCFA',.5,.35,.15,emit=.06); PD=mat('#6A6BB4',.38,0,.3)
SD=mat(['#5557A0','#4B6DB8','#3C8088'][i-1],.36,0,.35); MOON=mat('#FFFCFA',.55,.3,emit=.10)
def flat(L):
    for x,z,m in L: ball((x,.3,z),(.135,.08,.135),m)
def sign(x,z,s,m,t,size,ink):
    f=cloud(x,0,z,s,m); text(t,size,ink,Matrix.Translation((x-.02,0,z-.05*s))@UP,lambda u,v:f(u-.02,v-.05*s),.03)
if STONES:
    flat([[(1.4,3.21,PD),(-.92,3.21,PW),(-1.5,2.63,PD),(1.4,1.47,PW)],[(.67,.2,PW),(1.25,.2,SD)],[(1.16,3.06,SD),(1.74,2.48,PW),(-1.16,2.48,PW)]][i-1])
elif i==1:
    ball((.24,.9,2.05),1.02,MOON); ball((-.28,-.5,1.78),.9,PD)
    cloud(-1.3,-.9,.42,.78,W); cloud(1.35,-.3,.72,.66,W); cloud(.35,-1.4,.02,.5,W)
elif i==2:
    sign(-.42,2.55,1.12,W,'안녕',.5,INK); sign(.85,1.25,.86,mat('#6C9BDB',.45,.2),'Hi',.46,LT); sign(-.85,.62,.8,W,'你好',.36,INK)
    ball((1.25,1.5,3.1),.4,MOON)
else:
    b=mat('#3FA08C',.34,0,.35); ball((0,.9,1.9),1.14,MOON); bell((0,-.75,1.86),.72,b,b,9)
    cloud(-1.25,-1.0,.5,.8,W); cloud(1.3,-.6,.85,.66,W)
r=sc.render; r.engine='CYCLES'; r.resolution_x=1440; r.resolution_y=2532; r.film_transparent=True
r.use_border=True; r.use_crop_to_border=True; r.border_min_x=0; r.border_max_x=1; r.border_min_y=1-500/844; r.border_max_y=1
c=sc.cycles; c.samples=96; c.use_denoising=True; c.denoiser='OPENIMAGEDENOISE'; c.adaptive_threshold=.02; c.max_bounces=8; c.sample_clamp_indirect=4
sc.view_settings.view_transform='Khronos PBR Neutral'; r.image_settings.file_format='PNG'; r.image_settings.color_mode='RGBA'
r.filepath=OUT; bpy.ops.render.render(write_still=True)
