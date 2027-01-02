"""Renders the skill effects that only exist as shaders, as light on black. Runs the real telegraph shader in headless Edge.

Usage: python plates.py <folder> [discipline ...]   Writes <discipline>_light.png. Needs Windows with Edge.
"""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

SHADERS = Path(__file__).resolve().parents[2] / "src/main/telegraph-pack/assets/hecate/shaders"
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
SIZE = (888, 480)
CIRCLE, RECTANGLE = 0, 1
STRIKE = 2
# The camera and the areas: volume, style, colors, place, age and size.
PLATES = {
    "vanguard": dict(eye=(.3, 2.2, -5.2), look=(.3, 1.1, 0), areas=[dict(volume="CRACK", style="QUAKE", colors=(0x96694A, 0xFF7A28), shape=RECTANGLE, size=(1, 3), yaw=1.3, age=14)]),
    "swordstorm": dict(eye=(.5, 1.3, -3.8), look=(.5, 1.0, 0), areas=[dict(volume="VORTEX", style="STORM", colors=(0x86E8CC, 0xF4FFFC), size=(1.7, 0), age=30)]),
    "guardian": dict(eye=(.95, 2.5, -7), look=(.95, 1.5, 0), areas=[dict(volume="SANCTUM", style="BULWARK", colors=(0x4A94FF, 0xDDEEFF), size=(3.6, 0), inner=1.2, age=40)]),
    "inquisitor": dict(eye=(.9, 2.2, -5.6), look=(.9, 1.5, 0), areas=[dict(volume="VERDICT", style="BRAND", colors=(0xF4DCC0, 0xD8261C), size=(2.6, 0), age=30)]),
    "hierophant": dict(eye=(.55, 1.75, -3.5), look=(.55, 1.6, 0), areas=[dict(volume="SERAPH", style="PYRE", colors=(0xF0A020, 0xFFF0B4), size=(1.5, 0), inner=1, opening=3, age=30)]),
    "cutthroat": dict(eye=(.8, 1.7, -5.2), look=(.8, 1.1, 0), areas=[dict(volume="BLOODTIDE", style="BLOOD", colors=(0x8A0410, 0xE01C1C), size=(2.6, 0), charge=40, age=35)]),
    "shadow": dict(eye=(.9, 2.0, -6), look=(.9, 1.5, 0), areas=[dict(volume="SOULS", style="SHADOW", colors=(0x8A3CD8, 0xE070FF), size=(3, 0), age=40)]),
}


def include(name):
    return (SHADERS / "include" / name).read_text(encoding="utf-8").replace("\r", "")


def source(volumes, styles):
    post = (SHADERS / "post/telegraphs.fsh").read_text(encoding="utf-8").replace("\r", "")
    # Only what reads the data of the game is replaced.
    layout = re.sub(r"(?:void|bool) (?:readPlace|readTime|readLook|isActive|isNudge)\(.*?\n}\n", "", include("telegraph.glsl"), flags=re.S)
    loop = post[post.index("    float shade = 0.0;"):post.rindex("}")]
    loop = loop.replace("daylight(pixel, size)", "1.0").replace("normalAt(pixel, size, offset)", "vec3(0.0, 1.0, 0.0)")
    parts = ["""#version 300 es
precision highp float; precision highp int; precision highp sampler2D;
uniform sampler2D MainSampler; uniform float GameTime; const ivec3 CameraBlockPos = ivec3(0); const vec3 CameraOffset = vec3(0.0);
""", include("shader_data.glsl"), layout, include("telegraph_patterns.glsl"), include("telegraph_volumes.glsl"), include("telegraph_ultimates.glsl"), """
vec2 texCoord; out vec4 fragColor;
uniform vec3 eye, look; uniform int count; uniform vec4 A[4], B[4], C[4], D[4]; uniform vec3 P[4], S[4];
void readPlace(int i, out Telegraph t) { t.shape = int(A[i].x); t.style = int(A[i].y); t.flags = int(A[i].z); t.volume = int(A[i].w); t.center = B[i].xyz - eye; t.size = C[i].zw; }
void readTime(int i, inout Telegraph t) { t.age = B[i].w; t.charge = C[i].x; t.total = C[i].y; t.visible = 1.0; }
void readLook(int i, inout Telegraph t) { t.halfHeight = 2.5; t.innerRadius = D[i].y; t.yaw = D[i].z; t.halfAngle = D[i].w; t.primary = P[i]; t.secondary = S[i]; t.seed = 37.0; }
""", post[post.index("// These only hang in the air.\nbool isAirborne"):post.index("// Distance to the clear water")],
             post[post.index("// Areas that can push"):post.index("void main()")], """
void main() {
    ivec2 size = ivec2(%d, %d), pixel = ivec2(gl_FragCoord.xy); texCoord = gl_FragCoord.xy / vec2(size); uint blocks = (1u << uint(count)) - 1u;
    vec3 ahead = normalize(look - eye), right = normalize(cross(ahead, vec3(0, 1, 0))), up = cross(right, ahead);
    vec2 q = (texCoord * 2.0 - 1.0) * vec2(float(size.x) / float(size.y), 1.0) * 0.5;
    vec3 direction = normalize(ahead + right * q.x + up * q.y), normal = vec3(0.0), color = vec3(0.0);
    bool creature = false, veil = false, ground = direction.y < 0.0;
    float limit = ground ? -eye.y / direction.y : 1000.0, world = 1.0, seconds = 3.0; vec3 offset = direction * limit;
""" % SIZE, loop, "}\n"]
    text = "".join(parts)
    # Only what is needed, or the browser compiles for minutes.
    def keep(match):
        name = re.sub("([A-Z])", r"_\1", match[2]).upper()
        return match[0] if name in (volumes if match[3] == "Volume" else styles) else match[1] + "vec3(0.0);"
    head, tail = text.split("vec3 volume(Telegraph t, vec3 direction", 1)
    end = tail.index("\n}\n")
    tail = re.sub(r"(light = (?:since < -4.0 \? vec3\(0.0\) : )?)(\w+)(Volume)\(.*;", keep, tail[:end]) + tail[end:]
    return re.sub(r"(paint = )(\w+)(Pattern)\(.*;", keep, head + "vec3 volume(Telegraph t, vec3 direction" + tail)


PAGE = """<body style="margin:0;background:#000"><canvas id=c width=%d height=%d></canvas><script>
const plate=%s,g=c.getContext('webgl2',{preserveDrawingBuffer:true,antialias:false});
function fail(m){document.body.innerText='SHADER '+m;document.title='failed';throw m}
function sh(t,s){const o=g.createShader(t);g.shaderSource(o,s);g.compileShader(o);if(!g.getShaderParameter(o,g.COMPILE_STATUS))fail(g.getShaderInfoLog(o));return o}
const p=g.createProgram();g.attachShader(p,sh(g.VERTEX_SHADER,'#version 300 es\\nvoid main(){gl_Position=vec4(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.,0.,1.);}'));
g.attachShader(p,sh(g.FRAGMENT_SHADER,plate.source));g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))fail(g.getProgramInfoLog(p));
g.useProgram(p);const u=n=>g.getUniformLocation(p,n);g.bindTexture(g.TEXTURE_2D,g.createTexture());g.texImage2D(g.TEXTURE_2D,0,g.RGBA,1,1,0,g.RGBA,g.UNSIGNED_BYTE,new Uint8Array(4));
g.uniform3fv(u('eye'),plate.eye);g.uniform3fv(u('look'),plate.look);g.uniform1i(u('count'),plate.count);
for(const n of 'ABCD')g.uniform4fv(u(n),plate[n]);g.uniform3fv(u('P'),plate.P);g.uniform3fv(u('S'),plate.S);g.drawArrays(g.TRIANGLES,0,3);
</script>"""


def render(name, folder):
    plate = PLATES[name]
    numbers = dict(re.findall(r"const int ((?:VOLUME|STYLE)_\w+) = (\d+);", include("telegraph.glsl") + include("telegraph_volumes.glsl")))
    data = dict(eye=plate["eye"], look=plate["look"], count=len(plate["areas"]), A=[], B=[], C=[], D=[], P=[], S=[])
    for area in plate["areas"]:
        data["A"] += [area.get("shape", CIRCLE), int(numbers["STYLE_" + area["style"]]), area.get("flags", 0), int(numbers["VOLUME_" + area["volume"]])]
        data["B"] += [*area.get("at", (0, 0, 0)), area["age"]]
        data["C"] += [area.get("charge", 0), 1000, *area["size"]]
        data["D"] += [0, area.get("inner", 0), area.get("yaw", 0), area.get("opening", 0) * 3.14159 / 8]
        for key, color in zip("PS", area["colors"]):
            data[key] += [(color >> shift & 255) / 255 for shift in (16, 8, 0)]
    data["source"] = source({area["volume"] for area in plate["areas"]}, {area["style"] for area in plate["areas"]})
    out = (Path(folder) / f"{name}_light.png").resolve()
    out.unlink(missing_ok=True)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as work:
        page = Path(work) / "page.html"
        page.write_text(PAGE % (*SIZE, json.dumps(data)), encoding="utf-8")
        subprocess.run([EDGE, "--headless=new", "--use-angle=d3d11", "--ignore-gpu-blocklist", "--disable-gpu-watchdog", "--hide-scrollbars",
                        "--force-device-scale-factor=1", f"--user-data-dir={work}/profile", "--window-size=%d,%d" % SIZE, "--virtual-time-budget=20000", f"--screenshot={out}", page.as_uri()],
                       capture_output=True, timeout=180)
    print(name if out.exists() else f"{name} FAILED")


if __name__ == "__main__":
    for name in sys.argv[2:] or PLATES:
        render(name, sys.argv[1])
