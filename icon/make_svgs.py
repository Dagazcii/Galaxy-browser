import random

# ---------- Piezas compartidas ----------
DEFS = """
<defs>
  <linearGradient id="bgInk" x1="0.1" y1="0" x2="0.9" y2="1">
    <stop offset="0" stop-color="#3A2C24"/>
    <stop offset="0.55" stop-color="#17110E"/>
    <stop offset="1" stop-color="#080605"/>
  </linearGradient>
  <radialGradient id="bgGlow" cx="0.5" cy="1.05" r="0.75">
    <stop offset="0" stop-color="#D9202B" stop-opacity="0.55"/>
    <stop offset="0.55" stop-color="#D9202B" stop-opacity="0.10"/>
    <stop offset="1" stop-color="#D9202B" stop-opacity="0"/>
  </radialGradient>
  <radialGradient id="bgVignette" cx="0.5" cy="0.45" r="0.75">
    <stop offset="0.55" stop-color="#000" stop-opacity="0"/>
    <stop offset="1" stop-color="#000" stop-opacity="0.55"/>
  </radialGradient>

  <linearGradient id="bezel" x1="0.12" y1="0.05" x2="0.88" y2="0.95">
    <stop offset="0" stop-color="#FFF6DC"/>
    <stop offset="0.22" stop-color="#E6C27A"/>
    <stop offset="0.48" stop-color="#8E6B33"/>
    <stop offset="0.72" stop-color="#E9CD92"/>
    <stop offset="1" stop-color="#4B3516"/>
  </linearGradient>
  <linearGradient id="bezelInner" x1="0.9" y1="0.95" x2="0.1" y2="0.05">
    <stop offset="0" stop-color="#F1D9A0"/>
    <stop offset="0.5" stop-color="#5A4120"/>
    <stop offset="1" stop-color="#2A1D0C"/>
  </linearGradient>

  <radialGradient id="orbFill" cx="0.38" cy="0.33" r="0.85">
    <stop offset="0" stop-color="#34466A"/>
    <stop offset="0.45" stop-color="#16203A"/>
    <stop offset="0.8" stop-color="#080C18"/>
    <stop offset="1" stop-color="#03050A"/>
  </radialGradient>
  <linearGradient id="gloss" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#FFFFFF" stop-opacity="0.62"/>
    <stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/>
  </linearGradient>
  <radialGradient id="lowGlow" cx="0.5" cy="0.5" r="0.5">
    <stop offset="0" stop-color="#FF4A3D" stop-opacity="0.55"/>
    <stop offset="1" stop-color="#D9202B" stop-opacity="0"/>
  </radialGradient>
  <linearGradient id="rim" x1="0.1" y1="0.1" x2="0.9" y2="0.9">
    <stop offset="0" stop-color="#FFFFFF" stop-opacity="0.55"/>
    <stop offset="0.45" stop-color="#FFFFFF" stop-opacity="0"/>
    <stop offset="1" stop-color="#9DB8FF" stop-opacity="0.35"/>
  </linearGradient>

  <radialGradient id="glowRed"><stop offset="0" stop-color="#FF6A55" stop-opacity="1"/><stop offset="0.4" stop-color="#E5303A" stop-opacity="0.7"/><stop offset="1" stop-color="#D9202B" stop-opacity="0"/></radialGradient>
  <radialGradient id="glowWhite"><stop offset="0" stop-color="#FFF4DA" stop-opacity="0.95"/><stop offset="0.35" stop-color="#FFE2A8" stop-opacity="0.40"/><stop offset="1" stop-color="#FFE2A8" stop-opacity="0"/></radialGradient>
  <radialGradient id="glowBlue"><stop offset="0" stop-color="#E4F1FF" stop-opacity="0.95"/><stop offset="0.35" stop-color="#9CC8FF" stop-opacity="0.45"/><stop offset="1" stop-color="#9CC8FF" stop-opacity="0"/></radialGradient>

  <filter id="blurShadow" x="-30%" y="-100%" width="160%" height="300%"><feGaussianBlur stdDeviation="16"/></filter>
  <filter id="blurSoft" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="9"/></filter>
  <filter id="blurTiny" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="2.2"/></filter>
  <clipPath id="orbClip"><circle r="268"/></clipPath>
</defs>
"""

# Orión en el orbe (coordenadas relativas al centro; radio interior 268)
STARS = {
    "betel":  (-100, -150, "glowRed",   84, 13),
    "bell":   (  96, -138, "glowWhite", 58, 10),
    "meissa": (   0, -192, "glowWhite", 40,  7),
    "alnitak":(-54,  -12,  "glowWhite", 62, 12),
    "alnilam":(   0,    3, "glowWhite", 66, 13),
    "mintaka":(  54,   18, "glowWhite", 60, 12),
    "saiph":  ( -88,  138, "glowWhite", 56, 10),
    "rigel":  (  92,  152, "glowBlue",  86, 14),
}
LINES = [("meissa","betel"),("meissa","bell"),("betel","alnitak"),("bell","mintaka"),
         ("alnitak","alnilam"),("alnilam","mintaka"),("alnitak","saiph"),("mintaka","rigel")]

def orb():
    s = []
    # sombra de contacto
    s.append('<ellipse cx="0" cy="338" rx="235" ry="34" fill="#000" opacity="0.6" filter="url(#blurShadow)"/>')
    # aro de latón con bisel
    s.append('<circle r="300" fill="url(#bezel)"/>')
    s.append('<circle r="281" fill="url(#bezelInner)"/>')
    s.append('<circle r="275" fill="#0A0D16"/>')
    # cristal
    s.append('<circle r="268" fill="url(#orbFill)"/>')
    s.append('<g clip-path="url(#orbClip)">')
    # líneas de globo muy tenues
    g = '#DCE8FF'
    for rx in (95, 185, 268):
        s.append(f'<ellipse rx="{rx}" ry="268" fill="none" stroke="{g}" stroke-opacity="0.10" stroke-width="2.2"/>')
    for cy, ry in ((-150, 38), (0, 46), (150, 38)):
        s.append(f'<ellipse cy="{cy}" rx="262" ry="{ry}" fill="none" stroke="{g}" stroke-opacity="0.10" stroke-width="2.2"/>')
    # brillo rojo inferior (acento de marca)
    s.append('<ellipse cx="0" cy="232" rx="210" ry="86" fill="url(#lowGlow)" filter="url(#blurSoft)"/>')
    # constelación
    for a, b in LINES:
        x1, y1 = STARS[a][:2]; x2, y2 = STARS[b][:2]
        s.append(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="#FFE3D6" stroke-opacity="0.62" stroke-width="4.5" stroke-linecap="round"/>')
    for k, (x, y, glow, gr, core) in STARS.items():
        s.append(f'<circle cx="{x}" cy="{y}" r="{gr}" fill="url(#{glow})"/>')
        s.append(f'<circle cx="{x}" cy="{y}" r="{core}" fill="#FFFFFF"/>')
        s.append(f'<circle cx="{x}" cy="{y}" r="{core*0.55:.1f}" fill="#FFFFFF"/>')
    # destello de cuatro puntas en Betelgeuse y Rigel
    for k, L in (("betel", 78), ("rigel", 84)):
        x, y = STARS[k][:2]
        s.append(f'<path d="M{x-L},{y} L{x},{y-5} L{x+L},{y} L{x},{y+5}Z" fill="#fff" opacity="0.55"/>')
        s.append(f'<path d="M{x},{y-L} L{x+5},{y} L{x},{y+L} L{x-5},{y}Z" fill="#fff" opacity="0.55"/>')
    # reflejo de vidrio arriba a la izquierda
    s.append('<ellipse cx="-40" cy="-205" rx="190" ry="72" transform="rotate(-22 -40 -205)" fill="url(#gloss)" opacity="0.8"/>')
    # borde de Fresnel
    s.append('<circle r="261" fill="none" stroke="url(#rim)" stroke-width="14"/>')
    s.append('</g>')
    # destello especular sobre el latón
    s.append('<path d="M -203.6 -203.6 A 288 288 0 0 1 0 -288" fill="none" stroke="#FFFFFF" stroke-opacity="0.75" stroke-width="7" stroke-linecap="round" filter="url(#blurTiny)"/>')
    s.append('<path d="M 144.5 250.3 A 289 289 0 0 0 250.3 144.5" fill="none" stroke="#FFEBB8" stroke-opacity="0.5" stroke-width="6" stroke-linecap="round" filter="url(#blurTiny)"/>')
    return "\n".join(s)

def dust(seed=7, n=70):
    r = random.Random(seed)
    out = []
    for _ in range(n):
        x, y = r.uniform(0, 1024), r.uniform(0, 1024)
        out.append(f'<circle cx="{x:.0f}" cy="{y:.0f}" r="{r.uniform(1.2, 3.2):.1f}" fill="#FFF1D8" opacity="{r.uniform(0.15, 0.55):.2f}"/>')
    return "\n".join(out)

def bg_layer():
    return ('<rect width="1024" height="1024" fill="url(#bgInk)"/>'
            '<rect width="1024" height="1024" fill="url(#bgGlow)"/>' + dust() +
            '<rect width="1024" height="1024" fill="url(#bgVignette)"/>')

def svg(body, w=1024, extra_defs=""):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{w}" viewBox="0 0 1024 1024">'
            f'{DEFS}{extra_defs}{body}</svg>')

# ---------- Variantes ----------
# Primer plano adaptable: el orbe cabe en la zona segura (66 %)
open("foreground.svg", "w").write(svg(f'<g transform="translate(512 506) scale(0.99)">{orb()}</g>'))
# Fondo adaptable
open("background.svg", "w").write(svg(bg_layer()))
# Ícono completo (tienda y herencia): rectángulo redondeado con el orbe más grande
full = ('<clipPath id="tile"><rect width="1024" height="1024" rx="232"/></clipPath>'
        '<g clip-path="url(#tile)">' + bg_layer() +
        f'<g transform="translate(512 496) scale(1.22)">{orb()}</g>'
        '<rect x="3" y="3" width="1018" height="1018" rx="229" fill="none" stroke="#FFFFFF" stroke-opacity="0.16" stroke-width="6"/></g>')
open("icon_full.svg", "w").write(svg(full))
# Redondo
rnd = ('<clipPath id="disc"><circle cx="512" cy="512" r="512"/></clipPath>'
       '<g clip-path="url(#disc)">' + bg_layer() +
       f'<g transform="translate(512 500) scale(1.16)">{orb()}</g></g>')
open("icon_round.svg", "w").write(svg(rnd))
# Monocromo (iconos temáticos de Android 13+): solo silueta
mono_stars = "".join(f'<circle cx="{x}" cy="{y}" r="{max(14, core*1.5):.0f}" fill="#000"/>' for (x, y, g, gr, core) in STARS.values())
mono_lines = "".join(f'<line x1="{STARS[a][0]}" y1="{STARS[a][1]}" x2="{STARS[b][0]}" y2="{STARS[b][1]}" stroke="#000" stroke-width="9" stroke-linecap="round"/>' for a, b in LINES)
mono = (f'<g transform="translate(512 506) scale(0.99)">'
        '<circle r="290" fill="none" stroke="#000" stroke-width="30"/>'
        f'{mono_lines}{mono_stars}</g>')
open("monochrome.svg", "w").write(svg(mono))
print("SVG generados")
