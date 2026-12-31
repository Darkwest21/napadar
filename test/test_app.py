"""Průchod appkou v prohlížeči (bez telefonu)."""
import pathlib
from playwright.sync_api import sync_playwright

url = pathlib.Path(__file__).resolve().parent.parent.joinpath("index.html").as_uri()
with sync_playwright() as p:
    b = p.chromium.launch()
    g = b.new_page(viewport={"width": 390, "height": 844})
    err = []
    g.on("pageerror", lambda e: err.append(str(e)))
    g.goto(url)
    g.click("text=+ Nápad"); g.fill("#title", "Aplikace"); g.fill("#text", "text <b>& 'x'")
    g.click("text=+ Seznam"); g.fill("#title", "Nákup")
    g.fill("#draft", "mléko"); g.press("#draft", "Enter"); g.click("[data-a=tick]")
    g.click("text=← Domů / Aplikace"); assert g.locator(".card").count() == 1
    g.click("text=← Domů"); g.reload()
    assert g.locator(".card b").all_inner_texts() == ["Aplikace"]
    g.fill("#search", "mléko"); assert g.locator(".card b").all_inner_texts() == ["Nákup"]
    g.fill("#search", ""); g.click(".card"); assert g.input_value("#text") == "text <b>& 'x'"
    g.click("text=Do koše"); g.click("text=Koš (1)"); g.click("text=Obnovit"); g.click("text=← zpět")
    assert g.locator(".card").count() == 1
    g.click("text=+ Poznámka"); g.click("text=← Domů"); assert g.locator(".card").count() == 1
    g.click(".card"); g.click("text=Zámek"); g.click("text=← Domů")
    g.fill("#search", "mléko"); assert g.locator(".card").count() == 0
    g.fill("#search", ""); assert "zamčeno" in g.inner_text(".card")
    g.click(".card"); assert g.locator("text=Odemknout").count() == 1
    g.click("text=← Domů"); g.click("text=Aktualizace"); assert "Co je nového" in g.inner_text("footer")
    g.screenshot(path="/tmp/napadar.png")
    assert not err, err
    b.close()
print("OK")
