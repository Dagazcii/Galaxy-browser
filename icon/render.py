import sys, os
from playwright.sync_api import sync_playwright

def render_all(jobs):
    """jobs: lista de (svg, salida_png, tamaño_px, fondo_transparente)"""
    with sync_playwright() as p:
        b = p.chromium.launch()
        for svg, out, size, transparent in jobs:
            pg = b.new_page(viewport={"width": size, "height": size}, device_scale_factor=1)
            svg_text = open(svg, encoding="utf-8").read().replace(
                'width="1024" height="1024"', f'width="{size}" height="{size}"', 1)
            pg.set_content(
                "<html><body style='margin:0;background:transparent'>"
                f"<div style='width:{size}px;height:{size}px;line-height:0'>{svg_text}</div></body></html>")
            pg.screenshot(path=out, omit_background=transparent)
            pg.close()
        b.close()

if __name__ == "__main__":
    render_all([("icon_full.svg", "preview_full.png", 1024, True),
                ("foreground.svg", "preview_fg.png", 512, True)])
    print("ok")
