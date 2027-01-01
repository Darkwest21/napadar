"""Zátěž papíru a koše: náhodné hody; papír nesmí z obrazovky a nic se nesmí ztratit."""
import pathlib, random
from playwright.sync_api import sync_playwright

html = pathlib.Path(__file__).resolve().parent.parent.joinpath("index.html").read_text(encoding="utf-8")
# v každém snímku změří, kam až papír a karta pod prstem sahají
WATCH = """window.out=[];window.seen=0;(function f(){for(const e of document.querySelectorAll('#paper svg, .fly, .card.ghost')){const r=e.getBoundingClientRect();
 if(e.closest('#paper,.fly'))seen++;
 if(r.left<-8||r.top<-8||r.right>innerWidth+8||r.bottom>innerHeight+8)out.push([e.className.baseVal??e.className,Math.round(r.left),Math.round(r.top),Math.round(r.right),Math.round(r.bottom)])}requestAnimationFrame(f)})()"""
with sync_playwright() as p:
    b = p.chromium.launch()
    for w, h in [(360, 640), (390, 844), (480, 960)]:
        rnd = random.Random(w)
        g = b.new_page(viewport={"width": w, "height": h})
        err = []
        g.on("pageerror", lambda e: err.append(str(e)))
        g.route("http://napadar.test/**", lambda r: r.fulfill(body=html, content_type="text/html; charset=utf-8"))
        g.goto("http://napadar.test/")
        g.click("text=+ Nápad"); g.fill("#title", "T"); g.click("[data-a=folder]"); g.fill("#next","mapa"); g.press("#next","Enter")
        for t in ["jedna", "dvě", "velmi dlouhá poznámka která se nevejde na jeden řádek ani omylem", "čtyři", "pět"]:
            g.fill("#next", t); g.click("[data-a=padd]")
        g.evaluate(WATCH)
        rows = lambda: g.locator(".pt .body").all_inner_texts()
        settle = lambda: (g.wait_for_selector("#paper", state="detached", timeout=6000), g.wait_for_selector(".fly, .bit", state="detached", timeout=6000))
        gone = back = 0
        for n in range(30):
            before = rows(); i = rnd.randrange(len(before))
            a = g.locator(".pt .body").nth(i).bounding_box()
            g.mouse.move(a["x"] + rnd.randrange(5, int(a["width"]) - 5), a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(450)
            assert g.locator("#paper").count() == 1 and g.locator("#bin").is_visible(), n
            # někam táhnout (i za okraje) a rychle hodit
            g.mouse.move(rnd.choice([1, w / 2, w - 1, rnd.randrange(w)]), rnd.choice([1, h / 2, h - 1, rnd.randrange(h)]), steps=rnd.randrange(2, 8))
            g.mouse.move(rnd.choice([1, w / 2, w - 1]), rnd.choice([1, h / 3, h - 1]), steps=rnd.randrange(1, 4))
            g.mouse.up(); settle()
            after = rows()
            if after == before:
                back += 1; continue
            # smí zmizet jen ten puštěný řádek (do složky nebo do koše) a musí jít vrátit na místo
            assert after == before[:i] + before[i + 1:], (n, i, before, after)
            gone += 1
            g.click("[data-a=undo]"); settle(); assert rows() == before, (n, before, rows())
        # karta tažená za okraje a do koše
        for x, y in [(w / 2, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)]:   # (0, 0) je šipka: tam se karta schválně přesouvá ven
            a = g.locator(".grid .card").bounding_box()
            g.mouse.move(a["x"] + 20, a["y"] + 20); g.mouse.down(); g.wait_for_timeout(450); g.mouse.move(x, y, steps=6); g.mouse.up(); g.wait_for_timeout(300)
            assert g.locator(".card.ghost").count() == 0 and g.locator(".grid .card").count() == 1
        a, z = g.locator(".grid .card").bounding_box(), None
        g.mouse.move(a["x"] + 20, a["y"] + 20); g.mouse.down(); g.wait_for_timeout(450); z = g.locator("#bin").bounding_box()
        g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=8); g.mouse.up()
        g.wait_for_selector("#bin.ok", timeout=3000); g.screenshot(path=f"/tmp/eaten{w}.png"); assert g.locator(".grid .card").count() == 0
        g.click("[data-a=undo]"); g.wait_for_selector(".fly", timeout=2000); settle(); assert g.locator(".grid .card").count() == 1
        g.wait_for_timeout(1200); assert not g.locator("#bin").is_visible()
        # odchod zpět uprostřed pádu nesmí nic smazat
        n = len(rows()); a = g.locator(".pt .body").first.bounding_box()
        g.mouse.move(a["x"] + 10, a["y"] + 10); g.mouse.down(); g.wait_for_timeout(450); g.mouse.move(10, 300, steps=5); g.mouse.up()
        g.evaluate("window.napBack?napBack():document.querySelector('[data-a=back]').click()"); g.wait_for_timeout(2600)
        if g.locator(".card >> text=T").count(): g.click(".card >> text=T")
        assert len(rows()) == n and g.locator("#paper").count() == 0 and not g.locator("#bin").is_visible()
        assert not g.evaluate("out"), (w, h, g.evaluate("out")[:6])
        assert g.evaluate("seen") > 100 and not err, err
        print(f"{w}x{h}: 30 hodů OK, zmizelo a vráceno {gone}, zůstalo {back}")
        g.close()
    b.close()
