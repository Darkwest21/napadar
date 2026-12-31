# Nápadář

Nápady s větvemi, poznámky a seznamy pro Android, s widgety.

- `index.html` – celá appka, `android/` – obal, widgety, připomenutí a aktualizace
- `test/test_app.py` – průchod appkou v prohlížeči (Playwright)
- APK staví GitHub Actions, podpis je v secretu `KLIC` (`heslo:base64 klíče`)

## Verze
Jedno celé číslo všude: v appce, v „Co je nového“, v názvu vydání i v Androidu.
Číslo se píše jen jednou, jako první položka `CHLOG` v `index.html`. Každé vydání = o 1 víc než poslední.

## Pravidla
- Aktualizace běží celé uvnitř appky a jsou úplně dole.
- Na ikoně appky nikdy žádná červená tečka ani číslo.
- Ikona ve stejném kresleném stylu jako u ostatních appek.
