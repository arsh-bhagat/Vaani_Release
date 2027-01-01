"""Render the bundled policy as a self-contained page for review before publishing."""
from html import escape
from pathlib import Path
from sys import argv

source = Path(__file__).resolve().parents[1] / "app/src/main/assets/privacy.md"
body = []
for line in source.read_text(encoding="utf-8").splitlines():
    if not line.strip():
        continue
    tag = "h1" if line.startswith("# ") else "h2" if line.startswith("## ") else "p"
    text = escape(line.lstrip("# ").strip())
    email = "arshcybersphere@gmail.com"
    text = text.replace(email, f'<a href="mailto:{email}">{email}</a>')
    body.append(f"<{tag}>{text}</{tag}>")

page = """<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>VAANI privacy policy</title>
<style>
body{margin:0; background:#101721; color:#f3efe7; font:1.1rem/1.65 system-ui,sans-serif}
main{max-width:68ch; margin:auto; padding:clamp(1rem,5vw,4rem); overflow-wrap:anywhere}
h1,h2{line-height:1.2; letter-spacing:-.02em}
h1{border-top:.25rem solid #fd777c; padding-top:1rem}
h2{margin-top:2em; color:#abd7ff}
a,h1+p{color:#abd7ff}
@media print{body, h2, a, h1+p{background:white;color:black}}
</style></head><body><main>
""" + "\n".join(body) + "\n</main></body></html>\n"
Path(argv[1]).write_text(page, encoding="utf-8")
