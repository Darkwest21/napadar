"""Průchod appkou v prohlížeči (bez telefonu)."""
import pathlib
from playwright.sync_api import sync_playwright

html = pathlib.Path(__file__).resolve().parent.parent.joinpath("index.html").read_text(encoding="utf-8")
# přes http, ne file:// – tam se zápis do localStorage těsně před reload občas ztratil
url = "http://napadar.test/"
with sync_playwright() as p:
    b = p.chromium.launch()
    g = b.new_page(viewport={"width": 390, "height": 844})
    err = []
    g.on("pageerror", lambda e: err.append(str(e)))
    g.route(url + "**", lambda r: r.fulfill(body=html, content_type="text/html; charset=utf-8"))
    g.goto(url)
    # zápis z verze 1 se rozdělí na body a nic se neztratí
    g.add_init_script("""if(!sessionStorage.seed){sessionStorage.seed=1;localStorage.setItem('napadar',JSON.stringify({trash:[],items:{root:{kind:'napad',title:'',text:'',color:0,kids:['v'],todos:[],at:1},
      v:{kind:'napad',title:'Věžař',text:'kanóny atd. demo na\\nčtverečkovém papíru\\n\\nvylepšování <b>postav</b>\\n\\n\\nrozsáhlejší mapy',color:0,kids:[],todos:[],at:2}}}))}""")
    g.reload(); g.click(".card")
    body = lambda: g.locator(".pt .body").all_inner_texts()
    assert len(body()) == 3 and "čtverečkovém" in body()[0] and "<b>" in body()[1], body()
    g.fill("#next", "easter egg"); g.press("#next", "Enter"); assert body()[0] == "easter egg" and g.input_value("#next") == ""
    assert g.evaluate("document.activeElement.id") == "next"
    assert g.locator("#next").bounding_box()["y"] < g.locator(".pt").first.bounding_box()["y"]
    g.fill("#next", "rozepsané"); g.click("[aria-label=Zpět]"); g.click(".card"); assert body()[0] == "rozepsané", body()
    g.click(".pen >> nth=0"); g.fill("#pedit", ""); g.click(".pen >> nth=0")
    a, z = g.locator(".grip").nth(0).bounding_box(), g.locator(".rows > *").nth(3).bounding_box()
    g.mouse.move(a["x"] + 20, a["y"] + a["height"] / 2); g.mouse.down(); g.mouse.move(a["x"] + 20, z["y"] + z["height"] - 2, steps=12); g.mouse.up()
    assert body()[-1] == "easter egg", body()
    g.screenshot(path="/tmp/napadar.png")
    def drag(i, j):
        a, z = g.locator(".grip").nth(i).bounding_box(), g.locator(".rows > *").nth(j).bounding_box()
        g.mouse.move(a["x"] + 20, a["y"] + a["height"] / 2); g.mouse.down()
        g.mouse.move(a["x"] + 20, z["y"] + (2 if j < i else z["height"] - 2), steps=12); g.mouse.up()
    first = body()
    drag(3, 0); assert body() == [first[3]] + first[:3], body()
    drag(0, 3); assert body() == first, body()
    drag(3, 2); g.click(".pen >> nth=2"); g.fill("#pedit", "easter egg: nová mapa"); g.click(".pen >> nth=2")
    assert body()[2] == "easter egg: nová mapa" and g.locator("#pedit").count() == 0, body()
    g.click(".pt .body >> nth=0"); assert g.locator(".pt.done").count() == 1
    g.screenshot(path="/tmp/napadar.png")
    g.click(".pen >> nth=2"); g.screenshot(path="/tmp/napadar-edit.png"); g.fill("#pedit", ""); g.click(".pen >> nth=2"); assert len(body()) == 3, body()
    g.click("[data-a=menu]"); g.click("text=+ Složka"); g.fill("#title", "Mapy"); g.fill("#next", "brod"); g.click("[data-a=padd]"); g.click("[aria-label=Zpět]")
    assert g.locator(".card b").all_inner_texts() == ["Mapy"] and g.locator(".card span").count() == 0
    g.click(".card"); g.click("[data-a=menu]"); g.click("text=Rozpustit složku"); assert len(body()) == 5 and g.locator(".card").count() == 0, body()
    g.click("[data-a=menu]"); g.click("text=+ Seznam"); g.fill("#title", "Nákup"); g.fill("#draft", "mléko"); g.press("#draft", "Enter"); g.click("[data-a=tick]"); g.fill("#draft", "chleba"); g.press("#draft", "Enter"); drag(1, 0); assert g.locator(".todo .lbl").all_inner_texts() == ["chleba", "mléko"]
    g.click("[aria-label=Zpět]"); g.click("[aria-label=Zpět]"); g.reload()
    g.fill("#search", "mléko"); assert g.locator(".card b").all_inner_texts() == ["Nákup"]
    g.fill("#search", "kanóny"); assert g.locator(".card b").all_inner_texts() == ["Věžař"]
    g.fill("#search", ""); g.click("text=+ Poznámka"); g.click("[aria-label=Zpět]"); assert g.locator(".card").count() == 1
    g.click(".card"); g.click("[data-a=menu]"); g.click("text=Zámek"); g.click("[aria-label=Zpět]")
    g.fill("#search", "kanóny"); assert g.locator(".card").count() == 0
    g.fill("#search", ""); g.click(".card"); assert g.locator("text=Odemknout").count() == 1
    g.click("[aria-label=Zpět]"); g.click("[data-a=menu]") if g.locator("[data-a=menu]").count() else None
    g.click("[data-a=info]"); assert "Co je nového" in g.inner_text("footer"); g.click("[data-a=info]")
    assert g.locator(".updx").count() == 0; g.evaluate("napTag(999)"); g.screenshot(path="/tmp/upd.png")
    g.click(".updx"); assert "verze 999" in g.inner_text("footer"); g.click("[data-a=close]"); assert "verze 999" not in g.inner_text("footer")
    # vložení více řádků se rozdělí na samostatné nápady ve stejném pořadí
    g.reload(); g.click("text=+ Nápad"); g.fill("#title", "Vložené"); g.press("#title", "Enter")
    g.evaluate("const d=new DataTransfer();d.setData('text','první\\n\\ndruhý\\r\\ntřetí\\n');document.querySelector('#next').dispatchEvent(new ClipboardEvent('paste',{clipboardData:d,bubbles:true,cancelable:true}))")
    assert g.locator(".pt .body").all_inner_texts() == ["první", "druhý", "třetí"]
    g.click("[aria-label=Zpět]")
    # kopírování: vše (bez škrtnutých), nebo jen zaškrtnuté
    # zachytí text, který appka poslala do schránky
    g.evaluate("document.addEventListener('copy',()=>{const a=document.activeElement;window.copied=a.value.slice(a.selectionStart,a.selectionEnd)})")
    clip = lambda: g.evaluate("window.copied")
    g.click(".card >> text=Vložené"); g.click(".pt .body >> nth=1")
    g.click("[data-a=copy]"); assert g.inner_text("[data-a=docopy]") == "Kopírovat vše"; g.screenshot(path="/tmp/copy.png")
    g.click("[data-a=docopy]"); assert clip() == "Vložené\n- první\n- druhý (škrtnuto)\n- třetí", clip(); assert g.locator(".pick").count() == 0, clip()
    g.click("[data-a=copy]"); g.click(".pick >> nth=1"); g.click(".pick >> nth=2"); assert g.inner_text("[data-a=docopy]") == "Kopírovat vybrané (2)"
    g.click("[data-a=docopy]"); assert clip() == "druhý\ntřetí", clip()
    g.click("[data-a=copy]"); g.click("[aria-label=Zpět]"); assert g.locator(".pick").count() == 0 and g.locator(".grip").count() == 3
    g.screenshot(path="/tmp/pens.png"); g.click("[aria-label=Zpět]")
    # složka: vytvořit, přetáhnout do ní řádek, vrátit zpět, přesunout o úroveň výš
    rows = lambda: g.locator(".pt .body").all_inner_texts()
    def to(i, sel):
        a = g.locator(".grip").nth(i).bounding_box(); g.mouse.move(a["x"] + 20, a["y"] + a["height"] / 2); g.mouse.down()
        z = g.locator(sel).bounding_box(); g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=12); g.mouse.up()
    g.click(".card >> text=Vložené"); g.click("[data-a=folder]"); assert g.locator(".card").count() == 0 and g.get_attribute("[data-a=folder]", "aria-pressed") == "true"
    g.click("[data-a=folder]"); assert g.get_attribute("[data-a=folder]", "aria-pressed") == "false"
    g.click("[data-a=folder]"); g.fill("#next","jednotky"); g.press("#next","Enter"); g.click("[data-a=folder]"); g.fill("#next","mapa"); g.press("#next","Enter")
    assert g.locator(".card").count() == 2 and len(rows()) == 3
    to(1, ".card:has-text('mapa')"); assert rows() == ["první", "třetí"] and "položek: 1" in g.inner_text(".card:has-text('mapa')"), rows()
    g.screenshot(path="/tmp/folders.png")
    g.click("[data-a=undo]"); assert rows() == ["první", "druhý", "třetí"]
    to(1, ".card:has-text('mapa')"); g.click(".card >> text=mapa"); assert rows() == ["druhý"]
    to(0, "header [data-a=back]"); assert rows() == [] ; g.click("[aria-label=Zpět]"); assert rows() == ["druhý", "první", "třetí"], rows()
    # podržení textu: papír, přesun do složky; puštění mimo nic nezmění ani neškrtne
    g.click("[aria-label=Zpět]"); g.click(".card >> text=Vložené")
    def hold(i, sel=None, shot=False):
        a = g.locator(".pt .body").nth(i).bounding_box(); g.mouse.move(a["x"] + 30, a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(550)
        assert g.locator("#paper").count() == 1
        z = g.locator(sel).bounding_box() if sel else {"x": 40, "y": 600, "width": 0, "height": 0}
        g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=12)
        if shot: g.screenshot(path="/tmp/paper.png")
        g.mouse.up(); g.wait_for_selector("#paper", state="detached", timeout=5000)
    done = g.locator(".pt.done").count()
    # puštění vlevo dole mimo koš: papír spadne vedle a nic se nestane
    assert rows() == ["druhý", "první", "třetí"] and g.locator(".pt.done").count() == done
    hold(1, ".card:has-text('jednotky')", True); assert rows() == ["druhý", "třetí"], rows()
    g.click("[data-a=undo]"); assert len(rows()) == 3
    # složky: pořadí drží i po úpravě a jde měnit podržením a přetažením
    names = lambda: g.locator(".grid .card b").all_inner_texts()
    assert names() == ["jednotky", "mapa"] or names() == ["mapa", "jednotky"], names()
    first = names()
    g.click(f".card >> text={first[1]}"); g.fill("#next", "změna"); g.press("#next", "Enter"); g.click("[aria-label=Zpět]"); assert names() == first, names()
    def move_card(i, j):
        a, z = g.locator(".grid .card").nth(i).bounding_box(), g.locator(".grid .card").nth(j).bounding_box()
        g.mouse.move(a["x"] + 30, a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(550)
        g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=12); g.mouse.up()
    move_card(1, 0); assert names() == first[::-1] and g.locator(".grid").count() == 1, names()
    g.reload(); g.click(".card >> text=Vložené"); assert names() == first[::-1], names()
    # koš: přetažení, pád shora, vrácení; složka do koše a o úroveň výš
    assert not g.locator("#bin").is_visible()
    n = len(rows()); hold(1, "#bin", False); g.wait_for_timeout(300); assert len(rows()) == n - 1, rows()
    g.click("[data-a=undo]"); g.wait_for_selector(".fly", state="detached"); assert len(rows()) == n
    a = g.locator(".pt .body").nth(1).bounding_box(); g.mouse.move(a["x"] + 30, a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(550)
    g.mouse.move(195, 420, steps=8); g.wait_for_timeout(150); assert g.locator("#bin").is_visible(); g.screenshot(path="/tmp/bin.png"); g.mouse.up()
    g.wait_for_selector("#paper", state="detached", timeout=5000); assert len(rows()) == n - 1 and g.locator("#bin.ok").is_visible(), rows()
    g.wait_for_selector("#bin", state="hidden", timeout=3000)
    g.click("[data-a=undo]"); g.wait_for_selector(".fly", state="detached"); assert len(rows()) == n
    def card_to(name, sel):
        a = g.locator(f".grid .card:has-text('{name}')").bounding_box(); g.mouse.move(a["x"] + 30, a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(550)
        z = g.locator(sel).bounding_box(); g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=12); g.mouse.up()
        g.wait_for_selector(".card.ghost", state="detached"); g.wait_for_selector(".fly", state="detached")
    before = names(); card_to("mapa", "#bin"); assert names() == ["jednotky"], names()
    g.click("[data-a=undo]"); g.wait_for_selector(".fly", state="detached"); assert names() == before, names()
    card_to("mapa", "header [data-a=back]"); assert names() == ["jednotky"]
    g.click("[data-a=undo]"); g.wait_for_selector(".fly", state="detached"); assert names() == before, names()
    card_to("mapa", "header [data-a=back]"); g.click("[aria-label=Zpět]"); assert "mapa" in names(), names()
    home = names(); card_to("mapa", "#bin"); assert "mapa" not in names(); g.click("[data-a=undo]"); g.wait_for_selector(".fly", state="detached"); assert names() == home
    card_to("mapa", "#bin"); g.click(".card >> text=Vložené"); g.click("[data-a=folder]"); g.fill("#next","mapa"); g.press("#next","Enter")
    # kopírovat vše i se složkami
    g.evaluate("document.addEventListener('copy',()=>{const a=document.activeElement;window.copied=a.value.slice(a.selectionStart,a.selectionEnd)})")
    g.click("[data-a=copy]"); assert g.inner_text("[data-a=docopy]") == "Kopírovat vše i složky"; g.click("[data-a=docopy]")
    t = clip(); assert t.startswith("Vložené\n- ") and "\n\nVložené › jednotky\n(prázdné)" in t and "\n\nVložené › mapa\n(prázdné)" in t, t
    # ze složky ven podržením: pustit na šipku zpět
    g.click(".card >> text=mapa"); g.fill("#next", "ven"); g.press("#next", "Enter")
    a = g.locator(".pt .body").first.bounding_box(); g.mouse.move(a["x"] + 30, a["y"] + a["height"] / 2); g.mouse.down(); g.wait_for_timeout(550)
    z = g.locator("header [data-a=back]").bounding_box(); g.mouse.move(z["x"] + z["width"] / 2, z["y"] + z["height"] / 2, steps=12)
    assert "target" in g.get_attribute("header [data-a=back]", "class"); g.screenshot(path="/tmp/arrow.png"); g.mouse.up()
    assert "ven" not in rows() and "canout" not in g.get_attribute("header [data-a=back]", "class")
    g.click("[aria-label=Zpět]"); assert rows()[0] == "ven", rows()
    g.click(".pt .body >> nth=0", position={"x": 5, "y": 5}); g.click(".pen >> nth=0"); g.click("[data-a=pdel]")
    # smazat přejetím doleva (krátké přejetí nic neudělá) a vrátit
    def swipe(i, dx):
        a = g.locator(".pt .body").nth(i).bounding_box(); x, y = a["x"] + a["width"] - 20, a["y"] + a["height"] / 2
        g.mouse.move(x, y); g.mouse.down(); g.mouse.move(x - dx, y, steps=10); g.mouse.up()
    swipe(0, 50); assert len(rows()) == 3 and g.locator(".pt.done").count() == 1
    swipe(0, 200); assert rows() == ["první", "třetí"], rows()
    g.click("[data-a=undo]"); assert rows() == ["druhý", "první", "třetí"]
    # koš při úpravě
    g.click(".pen >> nth=1"); g.screenshot(path="/tmp/del.png"); g.click("[data-a=pdel]"); assert rows() == ["druhý", "třetí"]
    g.click("[data-a=undo]"); assert len(rows()) == 3
    g.click(".pt .body >> nth=2"); assert g.locator(".pt.done").count() == 2
    g.click("[aria-label=Zpět]")
    # obrázek: vložit, přetáhnout, zvětšit, smazat
    import base64
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAYAAABytg0kAAAAFklEQVR4nGP8z8Dwn4GBgYGJAQoAAB8IAgJ3ZB0lAAAAAElFTkSuQmCC")
    g.reload(); g.click("text=+ Nápad"); g.fill("#title", "Obrázky"); g.fill("#next", "text"); g.press("#next", "Enter")
    with g.expect_file_chooser() as fc: g.click("[data-a=img]")
    fc.value.set_files({"name": "a.png", "mimeType": "image/png", "buffer": png})
    g.wait_for_selector(".pic img"); assert g.locator(".rows > *").first.locator(".pic").count() == 1
    a, z = g.locator(".grip").nth(0).bounding_box(), g.locator(".rows > *").nth(1).bounding_box()
    g.mouse.move(a["x"] + 20, a["y"] + a["height"] / 2); g.mouse.down(); g.mouse.move(a["x"] + 20, z["y"] + z["height"] - 2, steps=12); g.mouse.up()
    assert g.locator(".rows > *").nth(1).locator(".pic").count() == 1
    g.click(".pic"); assert g.locator("#view img").is_visible(); g.click("#view"); assert not g.locator("#view").is_visible()
    g.reload(); g.click(".card >> text=Obrázky"); assert g.locator(".pic img").count() == 1
    g.click("[data-a=imgdel]"); g.click("[data-a=imgdel]"); assert g.locator(".pic").count() == 0 and g.locator(".pt .body").all_inner_texts() == ["text"]
    assert not err, err
    b.close()
print("OK")
