#!/usr/bin/env python3
"""DragonMine v1.9 local HTTP server + .apkg exporter (stdlib only)."""
import argparse
import base64
import hashlib
import html
import json
import mimetypes
import os
import socket
import sqlite3
import tempfile
import time
import uuid
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

DECK_ID = 1734620001001
MODEL_CLOZE_ID = 1734620002001
MODEL_DYN_ID = 1734620003001
SEP = "\x1f"
WWW_DIR = Path(__file__).resolve().parent / "www"


def esc_html(s: str) -> str:
    return html.escape(s or "", quote=False).replace("\n", "<br>")


def field_checksum(data: str) -> int:
    digest = hashlib.sha1(data.encode("utf-8")).digest()
    return int.from_bytes(digest[:4], "big")


def make_fields(names):
    return [
        {
            "name": name,
            "ord": i,
            "sticky": False,
            "rtl": False,
            "font": "Arial",
            "size": 20,
            "media": [],
        }
        for i, name in enumerate(names)
    ]


def build_apkg_bytes(payload: dict) -> tuple[bytes, str]:
    deck_name = payload.get("deckName") or "DragonMine Chinese"
    mode = payload.get("mode") or "separate"
    include_tts = bool(payload.get("includeTts", True))
    story_context = bool(payload.get("storyContext", False))
    cards = payload.get("cards") or []

    now_ms = int(time.time() * 1000)
    now_sec = now_ms // 1000

    with tempfile.TemporaryDirectory(prefix="dm_apkg_") as tmp:
        work_dir = Path(tmp)
        db_path = work_dir / "collection.anki2"
        conn = sqlite3.connect(str(db_path))
        cur = conn.cursor()

        cur.executescript(
            """
            CREATE TABLE col (id integer primary key, crt integer not null, mod integer not null, scm integer not null, ver integer not null, dty integer not null, usn integer not null, ls integer not null, conf text not null, models text not null, decks text not null, dconf text not null, tags text not null);
            CREATE TABLE notes (id integer primary key, guid text not null, mid integer not null, mod integer not null, usn integer not null, tags text not null, flds text not null, sfld integer not null, csum integer not null, flags integer not null, data text not null);
            CREATE TABLE cards (id integer primary key, nid integer not null, did integer not null, ord integer not null, mod integer not null, usn integer not null, type integer not null, queue integer not null, due integer not null, ivl integer not null, factor integer not null, reps integer not null, lapses integer not null, left integer not null, odue integer not null, odid integer not null, flags integer not null, data text not null);
            CREATE TABLE revlog (id integer primary key, cid integer not null, usn integer not null, ease integer not null, ivl integer not null, lastIvl integer not null, factor integer not null, time integer not null, type integer not null);
            CREATE TABLE graves (usn integer not null, oid integer not null, type integer not null);
            CREATE INDEX ix_notes_usn ON notes (usn);
            CREATE INDEX ix_cards_usn ON cards (usn);
            CREATE INDEX ix_revlog_usn ON revlog (usn);
            CREATE INDEX ix_cards_nid ON cards (nid);
            CREATE INDEX ix_cards_sched ON cards (did, queue, due);
            CREATE INDEX ix_revlog_cid ON revlog (cid);
            CREATE INDEX ix_notes_csum ON notes (csum);
            """
        )

        css = (
            ".card { font-family: 'Noto Sans SC', sans-serif; font-size: 22px; text-align: center; color: #f7f2e7; background: #101713; padding: 16px; } "
            ".cloze { font-weight: bold; color: #e2c685; } "
            ".scene-img img { max-width: 100%; border-radius: 12px; margin: 12px auto; border: 1px solid #d4af6a; display: block; } "
            ".pinyin { font-size: 19px; margin: 8px 0; } "
            ".t1 { color: #f87171; } .t2 { color: #fbbf24; } .t3 { color: #34d399; } .t4 { color: #60a5fa; } .t0 { color: #cbd5e1; } "
            ".py-cloze { font-weight: 900; text-decoration: underline; background: rgba(212,175,106,0.22); border-radius: 4px; padding: 0 3px; } "
            ".spotlight { font-size: 20px; font-weight: 800; color: #e2c685; margin: 6px 0; } "
            ".pleco { font-size: 13px; color: #8fb89a; text-decoration: none; border: 1px solid rgba(143,184,154,0.4); border-radius: 999px; padding: 2px 8px; margin-left: 6px; } "
            ".tts-word { font-size: 13px; color: #a8b5ac; margin-top: 4px; } "
            ".meaning { font-size: 18px; color: #d6ded8; margin: 6px 0; } "
            ".hmm { font-size: 14px; color: #a8b5ac; font-style: italic; margin-top: 6px; }"
        )

        cloze_model = {
            "id": MODEL_CLOZE_ID,
            "name": "DragonMine Cloze",
            "type": 1,
            "mod": now_sec,
            "usn": -1,
            "sortf": 0,
            "did": DECK_ID,
            "css": css,
            "latexPre": "",
            "latexPost": "",
            "req": [[0, "any", [0]]],
            "tags": [],
            "vers": [],
            "flds": make_fields(["Text", "Image", "Pinyin", "Meaning", "HMM", "TTS", "BackImage", "TargetWord"]),
            "tmpls": [{
                "name": "Cloze",
                "ord": 0,
                "qfmt": "<div class='sentence'>{{cloze:Text}}</div><div class='scene-img'>{{Image}}</div>",
                "afmt": "<div class='sentence'>{{cloze:Text}}</div><hr id='answer'>{{#TargetWord}}<div class='spotlight'>{{TargetWord}} <a class='pleco' href='plecoapi://x-callback-url/s?q={{text:TargetWord}}'>&#x1F50D; Pleco</a></div>{{/TargetWord}}<div class='pinyin'>{{Pinyin}}</div><div class='meaning'>{{Meaning}}</div>{{#HMM}}<div class='hmm'>&#x1F3AC; {{HMM}}</div>{{/HMM}}<div class='scene-img'>{{BackImage}}</div>{{#TargetWord}}<div class='tts-word'>Word: {{tts zh_CN:TargetWord}}</div>{{/TargetWord}}{{#TTS}}<div class='tts'>Line: {{tts zh_CN:TTS}}</div>{{/TTS}}",
                "bqfmt": "",
                "bafmt": "",
                "did": None,
            }],
        }

        dyn_model = {
            "id": MODEL_DYN_ID,
            "name": "DragonMine Dynamic",
            "type": 0,
            "mod": now_sec,
            "usn": -1,
            "sortf": 0,
            "did": DECK_ID,
            "css": css,
            "latexPre": "",
            "latexPost": "",
            "req": [[0, "any", [0]]],
            "tags": [],
            "vers": [],
            "flds": make_fields(["SentencesJson", "Image", "Meaning", "HMM", "TTS", "BackImage", "TargetWord"]),
            "tmpls": [{
                "name": "Rotating Recall",
                "ord": 0,
                "qfmt": "<div id='dm-raw' style='display:none'>{{SentencesJson}}</div><div id='dm-q' class='sentence'></div><div class='scene-img'>{{Image}}</div><script>(function(){try{var arr=JSON.parse(document.getElementById('dm-raw').textContent);var idx=Math.floor(Math.random()*arr.length);sessionStorage.setItem('dm_idx',idx);document.getElementById('dm-q').innerHTML=arr[idx].maskedHtml||arr[idx].plain;}catch(e){}})();</script>",
                "afmt": "<div id='dm-raw' style='display:none'>{{SentencesJson}}</div><div id='dm-a' class='sentence'></div><div id='dm-spot' class='spotlight'></div><div id='dm-py' class='pinyin'></div><hr id='answer'><div id='dm-mean' class='meaning'>{{Meaning}}</div>{{#HMM}}<div class='hmm'>&#x1F3AC; {{HMM}}</div>{{/HMM}}<div class='scene-img'>{{BackImage}}</div>{{#TargetWord}}<div class='tts-word'>Word: {{tts zh_CN:TargetWord}}</div>{{/TargetWord}}{{#TTS}}<div class='tts'>Line: {{tts zh_CN:TTS}}</div>{{/TTS}}<script>(function(){try{var arr=JSON.parse(document.getElementById('dm-raw').textContent);var idx=parseInt(sessionStorage.getItem('dm_idx')||'0',10)%arr.length;document.getElementById('dm-a').innerHTML=arr[idx].revealHtml||arr[idx].plain;document.getElementById('dm-py').innerHTML=arr[idx].pinyinHtml||arr[idx].pinyin||'';if(arr[idx].hint){document.getElementById('dm-mean').textContent=arr[idx].hint;}var tw=arr[idx].targetWord||'';if(tw){document.getElementById('dm-spot').innerHTML=tw+' <a class=pleco href=plecoapi://x-callback-url/s?q='+encodeURIComponent(tw.split(' ')[0])+'>&#x1F50D; Pleco</a>';}}catch(e){}})();</script>",
                "bqfmt": "",
                "bafmt": "",
                "did": None,
            }],
        }

        models = {str(MODEL_CLOZE_ID): cloze_model, str(MODEL_DYN_ID): dyn_model}
        decks = {
            str(DECK_ID): {
                "id": DECK_ID,
                "name": deck_name,
                "mod": now_sec,
                "usn": -1,
                "lrnToday": [0, 0],
                "revToday": [0, 0],
                "newToday": [0, 0],
                "timeToday": [0, 0],
                "collapsed": False,
                "browserCollapsed": False,
                "desc": "Mined with DragonMine",
                "dyn": 0,
                "conf": 1,
                "extendNew": 10,
                "extendRev": 50,
            }
        }
        conf = {
            "nextPos": 1, "estTimes": True, "activeDecks": [1], "sortType": "noteFld",
            "timeLim": 0, "sortBackwards": False, "addToCur": True, "curDeck": 1,
            "newBury": True, "newSpread": 0, "dueCounts": True,
            "curModel": MODEL_CLOZE_ID, "collapseTime": 1200,
        }
        dconf = {
            "1": {
                "id": 1, "name": "Default", "mod": 0, "usn": 0, "maxTaken": 60,
                "autoplay": True, "timer": 0, "replayq": True,
                "new": {"bury": True, "delays": [1, 10], "initialFactor": 2500, "ints": [1, 4, 7], "order": 1, "perDay": 20},
                "rev": {"bury": True, "ease4": 1.3, "fuzz": 0.05, "ivlFct": 1, "maxIvl": 36500, "minSpace": 1, "perDay": 200},
                "lapse": {"delays": [10], "leechAction": 0, "leechFails": 8, "minInt": 1, "mult": 0},
            }
        }
        cur.execute(
            "INSERT INTO col VALUES (1,?,?,?,?,0,0,0,?,?,?,?,'{}')",
            (now_sec, now_ms, now_ms, 11, json.dumps(conf), json.dumps(models), json.dumps(decks), json.dumps(dconf)),
        )

        media_map = {}
        media_files = []
        media_idx = 0
        base_id = now_ms
        due_counter = 1

        def save_data_url(data_url: str, suffix: str) -> str:
            nonlocal media_idx
            if not data_url.startswith("data:image/") or "," not in data_url:
                return ""
            b64 = data_url.split(",", 1)[1]
            raw = base64.b64decode(b64)
            media_name = f"dm_{base_id}_{media_idx}{suffix}.jpg"
            mf = work_dir / str(media_idx)
            mf.write_bytes(raw)
            media_map[str(media_idx)] = media_name
            media_files.append((str(media_idx), mf))
            media_idx += 1
            return f'<img src="{media_name}">'

        for card in cards:
            img_url = card.get("image") or ""
            img_tag = save_data_url(img_url, "")
            back_url = card.get("backImage") or ""
            back_img_tag = save_data_url(back_url, "_back") if (back_url and back_url != img_url) else img_tag
            meaning = esc_html(card.get("meaning", ""))
            hmm = esc_html(card.get("hmm", ""))
            sentences = card.get("sentences") or []
            if not sentences:
                continue

            if mode == "dynamic" and len(sentences) > 1:
                first_plain = sentences[0].get("plain", "DragonMine")
                tts_str = first_plain if include_tts else ""
                first_target = sentences[0].get("targetWord", "") if include_tts else ""
                flds = SEP.join([json.dumps(sentences, ensure_ascii=False), img_tag, meaning, hmm, tts_str, back_img_tag, first_target])
                nid = base_id + due_counter * 10
                cur.execute("INSERT INTO notes VALUES (?,?,?,?,?,?,?,?,?,0,'')", (nid, uuid.uuid4().hex[:10], MODEL_DYN_ID, now_sec, -1, " dragonmine ", flds, first_plain, field_checksum(first_plain)))
                cur.execute("INSERT INTO cards VALUES (?,?,?,?,?,?,0,0,?,0,0,0,0,0,0,0,0,'')", (nid + 1, nid, DECK_ID, 0, now_sec, -1, due_counter))
                due_counter += 1
            else:
                for sent in sentences:
                    plain = sent.get("plain", "")
                    cloze_text = (sent.get("ankiCloze") or plain).replace("\n", "<br>")
                    if story_context and len(sentences) > 1:
                        ctx_parts = []
                        for k, ks in enumerate(sentences):
                            if k == s_idx:
                                ctx_parts.append("<span style='color:#e2c685'>&#9654; [this line]</span>")
                            else:
                                ctx_parts.append(esc_html(ks.get("plain", "")))
                        cloze_text += "<div style='font-size:15px;color:#8fa699;margin-top:8px;line-height:1.45'>" + "<br>".join(ctx_parts) + "</div>"
                    pinyin_html = sent.get("pinyinHtml") or esc_html(sent.get("pinyin", ""))
                    line_hint = (sent.get("hint") or "").strip()
                    eff_meaning = esc_html(line_hint) if line_hint else meaning
                    tts_str = plain if include_tts else ""
                    target_word = sent.get("targetWord", "") if include_tts else ""
                    flds = SEP.join([cloze_text, img_tag, pinyin_html, eff_meaning, hmm, tts_str, back_img_tag, target_word])
                    nid = base_id + due_counter * 10
                    cur.execute("INSERT INTO notes VALUES (?,?,?,?,?,?,?,?,?,0,'')", (nid, uuid.uuid4().hex[:10], MODEL_CLOZE_ID, now_sec, -1, " dragonmine ", flds, plain, field_checksum(plain)))
                    cur.execute("INSERT INTO cards VALUES (?,?,?,?,?,?,0,0,?,0,0,0,0,0,0,0,0,'')", (nid + 1, nid, DECK_ID, 0, now_sec, -1, due_counter))
                    due_counter += 1

        conn.commit()
        conn.close()

        out_name = f"DragonMine_{now_sec}.apkg"
        out_zip = work_dir / out_name
        with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            zf.write(db_path, "collection.anki2")
            zf.writestr("media", json.dumps(media_map))
            for arc_name, mf in media_files:
                zf.write(mf, arc_name)
        return out_zip.read_bytes(), out_name


class DragonMineHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        req_path = self.path.split("?", 1)[0]
        if req_path == "/":
            req_path = "/index.html"
        target = (WWW_DIR / req_path.lstrip("/")).resolve()
        if not str(target).startswith(str(WWW_DIR.resolve())) or not target.is_file():
            self.send_error(404, "Not Found")
            return
        if target.suffix == '.wasm':
            ctype = 'application/wasm'
        elif target.suffix == '.gz':
            ctype = 'application/gzip'
        else:
            ctype, _ = mimetypes.guess_type(str(target))
        data = target.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", ctype or "application/octet-stream")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        if self.path.split("?", 1)[0] != "/api/export":
            self.send_error(404, "Not Found")
            return
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length)
        try:
            payload = json.loads(raw.decode("utf-8"))
            apkg_bytes, fname = build_apkg_bytes(payload)
        except Exception as e:
            msg = str(e).encode("utf-8")
            self.send_response(500)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(msg)))
            self.end_headers()
            self.wfile.write(msg)
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Disposition", f'attachment; filename="{fname}"')
        self.send_header("Content-Length", str(len(apkg_bytes)))
        self.end_headers()
        self.wfile.write(apkg_bytes)

    def log_message(self, fmt, *args):
        pass


def get_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"


def main():
    ap = argparse.ArgumentParser(description="DragonMine local web server")
    ap.add_argument("--host", default="0.0.0.0", help="Bind address (default 0.0.0.0)")
    ap.add_argument("--port", type=int, default=8765, help="Port (default 8765)")
    args = ap.parse_args()

    srv = ThreadingHTTPServer((args.host, args.port), DragonMineHandler)
    lan_ip = get_lan_ip()
    print(f"DragonMine v1.13 (with offline OCR) server running!")
    print(f"  Local:   http://localhost:{args.port}")
    print(f"  iPad/LAN: http://{lan_ip}:{args.port}")
    print("Press Ctrl+C to stop.")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped.")
        srv.server_close()


if __name__ == "__main__":
    main()
