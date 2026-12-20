package com.nara.dragonmine;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ApkgBuilder {
    private static final long DECK_ID = 1734620001001L;
    private static final long MODEL_CLOZE_ID = 1734620002001L;
    private static final long MODEL_DYN_ID = 1734620003001L;
    private static final String SEP = "\u001f";

    public static File build(Context ctx, String payloadJson) throws Exception {
        JSONObject payload = new JSONObject(payloadJson);
        String deckName = payload.optString("deckName", "DragonMine Chinese");
        String mode = payload.optString("mode", "separate");
        boolean includeTts = payload.optBoolean("includeTts", true);
        boolean storyContext = payload.optBoolean("storyContext", false);
        JSONArray cards = payload.getJSONArray("cards");

        File exportsDir = new File(ctx.getFilesDir(), "exports");
        if (!exportsDir.exists()) exportsDir.mkdirs();
        File workDir = new File(ctx.getCacheDir(), "apkg_work_" + System.currentTimeMillis());
        workDir.mkdirs();
        File dbFile = new File(workDir, "collection.anki2");

        long nowSec = System.currentTimeMillis() / 1000L;
        long nowMs = System.currentTimeMillis();

        SQLiteDatabase db = null;
        try {
        db = SQLiteDatabase.openOrCreateDatabase(dbFile, null);
        createSchema(db);
        insertCol(db, deckName, nowSec, nowMs);

        JSONObject mediaMap = new JSONObject();
        List<File> mediaFiles = new ArrayList<>();
        int mediaIdx = 0;
        long baseId = nowMs;
        int dueCounter = 1;

        for (int i = 0; i < cards.length(); i++) {
            JSONObject card = cards.getJSONObject(i);
            String imgDataUrl = card.optString("image", "");
            String imgTag = "";
            if (imgDataUrl.startsWith("data:image/") && imgDataUrl.contains(",")) {
                String b64 = imgDataUrl.substring(imgDataUrl.indexOf(',') + 1);
                byte[] imgBytes = Base64.decode(b64, Base64.DEFAULT);
                String mediaName = "dm_" + baseId + "_" + mediaIdx + ".jpg";
                File mf = new File(workDir, String.valueOf(mediaIdx));
                try (FileOutputStream fos = new FileOutputStream(mf)) {
                    fos.write(imgBytes);
                }
                mediaMap.put(String.valueOf(mediaIdx), mediaName);
                mediaFiles.add(mf);
                mediaIdx++;
                imgTag = "<img src=\"" + mediaName + "\">";
            }
            String backImgDataUrl = card.optString("backImage", "");
            String backImgTag = imgTag;
            if (backImgDataUrl.startsWith("data:image/") && backImgDataUrl.contains(",") && !backImgDataUrl.equals(imgDataUrl)) {
                String b64b = backImgDataUrl.substring(backImgDataUrl.indexOf(",") + 1);
                byte[] backBytes = Base64.decode(b64b, Base64.DEFAULT);
                String backMediaName = "dm_" + baseId + "_" + mediaIdx + "_back.jpg";
                File mfb = new File(workDir, String.valueOf(mediaIdx));
                try (FileOutputStream fos = new FileOutputStream(mfb)) { fos.write(backBytes); }
                mediaMap.put(String.valueOf(mediaIdx), backMediaName);
                mediaFiles.add(mfb);
                mediaIdx++;
                backImgTag = "<img src=\"" + backMediaName + "\">";
            }

            String meaning = escHtml(card.optString("meaning", ""));
            String hmm = escHtml(card.optString("hmm", ""));
            JSONArray sentences = card.optJSONArray("sentences");
            if (sentences == null || sentences.length() == 0) continue;

            if ("dynamic".equals(mode) && sentences.length() > 1) {
                String ttsStr = "";
                if (includeTts) {
                    String firstPlain = sentences.getJSONObject(0).optString("plain", "");
                    ttsStr = firstPlain;
                }
                String firstTarget = includeTts ? sentences.getJSONObject(0).optString("targetWord", "") : ""; String flds = sentences.toString() + SEP + imgTag + SEP + meaning + SEP + hmm + SEP + ttsStr + SEP + backImgTag + SEP + firstTarget;
                long nid = baseId + (dueCounter * 10L);
                String firstPlain = sentences.getJSONObject(0).optString("plain", "DragonMine");
                insertNote(db, nid, MODEL_DYN_ID, nowSec, flds, firstPlain);
                insertCard(db, nid + 1, nid, DECK_ID, 0, nowSec, dueCounter++);
            } else {
                for (int s = 0; s < sentences.length(); s++) {
                    JSONObject sent = sentences.getJSONObject(s);
                    String clozeText = sent.optString("ankiCloze", sent.optString("plain", "")).replace("\n", "<br>");
                    if (storyContext && sentences.length() > 1) {
                        StringBuilder ctxSb = new StringBuilder("<div style='font-size:15px;color:#8fa699;margin-top:8px;line-height:1.45'>");
                        for (int k = 0; k < sentences.length(); k++) {
                            if (k > 0) ctxSb.append("<br>");
                            if (k == s) ctxSb.append("<span style='color:#e2c685'>&#9654; [this line]</span>");
                            else ctxSb.append(escHtml(sentences.getJSONObject(k).optString("plain", "")));
                        }
                        ctxSb.append("</div>");
                        clozeText += ctxSb.toString();
                    }
                    String plain = sent.optString("plain", "");
                    String pinyinHtml = sent.optString("pinyinHtml", escHtml(sent.optString("pinyin", "")));
                    String ttsStr = includeTts ? plain : "";
                    String lineHint = sent.optString("hint", "").trim();
                    String effMeaning = lineHint.isEmpty() ? meaning : escHtml(lineHint);
                    String targetWord = sent.optString("targetWord", ""); String flds = clozeText + SEP + imgTag + SEP + pinyinHtml + SEP + effMeaning + SEP + hmm + SEP + ttsStr + SEP + backImgTag + SEP + (includeTts ? targetWord : "");
                    long nid = baseId + (dueCounter * 10L);
                    insertNote(db, nid, MODEL_CLOZE_ID, nowSec, flds, plain);
                    insertCard(db, nid + 1, nid, DECK_ID, 0, nowSec, dueCounter++);
                }
            }
        }

        db.close();

        File mediaJsonFile = new File(workDir, "media");
        try (FileOutputStream fos = new FileOutputStream(mediaJsonFile)) {
            fos.write(mediaMap.toString().getBytes(StandardCharsets.UTF_8));
        }

        String outName = "DragonMine_" + (System.currentTimeMillis() / 1000L) + ".apkg";
        File outApkg = new File(exportsDir, outName);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outApkg))) {
            addToZip(zos, dbFile, "collection.anki2");
            addToZip(zos, mediaJsonFile, "media");
            for (File mf : mediaFiles) {
                addToZip(zos, mf, mf.getName());
            }
        }

        return outApkg;
        } finally {
            if (db != null && db.isOpen()) try { db.close(); } catch (Exception ignored) {}
            deleteRecursive(workDir);
        }
    }

    private static void createSchema(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE col (id integer primary key, crt integer not null, mod integer not null, scm integer not null, ver integer not null, dty integer not null, usn integer not null, ls integer not null, conf text not null, models text not null, decks text not null, dconf text not null, tags text not null)");
        db.execSQL("CREATE TABLE notes (id integer primary key, guid text not null, mid integer not null, mod integer not null, usn integer not null, tags text not null, flds text not null, sfld integer not null, csum integer not null, flags integer not null, data text not null)");
        db.execSQL("CREATE TABLE cards (id integer primary key, nid integer not null, did integer not null, ord integer not null, mod integer not null, usn integer not null, type integer not null, queue integer not null, due integer not null, ivl integer not null, factor integer not null, reps integer not null, lapses integer not null, left integer not null, odue integer not null, odid integer not null, flags integer not null, data text not null)");
        db.execSQL("CREATE TABLE revlog (id integer primary key, cid integer not null, usn integer not null, ease integer not null, ivl integer not null, lastIvl integer not null, factor integer not null, time integer not null, type integer not null)");
        db.execSQL("CREATE TABLE graves (usn integer not null, oid integer not null, type integer not null)");
        db.execSQL("CREATE INDEX ix_notes_usn ON notes (usn)");
        db.execSQL("CREATE INDEX ix_cards_usn ON cards (usn)");
        db.execSQL("CREATE INDEX ix_revlog_usn ON revlog (usn)");
        db.execSQL("CREATE INDEX ix_cards_nid ON cards (nid)");
        db.execSQL("CREATE INDEX ix_cards_sched ON cards (did, queue, due)");
        db.execSQL("CREATE INDEX ix_revlog_cid ON revlog (cid)");
        db.execSQL("CREATE INDEX ix_notes_csum ON notes (csum)");
    }

    private static void insertCol(SQLiteDatabase db, String deckName, long nowSec, long nowMs) throws Exception {
        String css = ".card { font-family: 'Noto Sans SC', sans-serif; font-size: 22px; text-align: center; color: #f7f2e7; background: #101713; padding: 16px; } " +
                     ".cloze { font-weight: bold; color: #e2c685; } " +
                     ".scene-img img { max-width: 100%; border-radius: 12px; margin: 12px auto; border: 1px solid #d4af6a; display: block; } " +
                     ".pinyin { font-size: 19px; margin: 8px 0; } " +
                     ".t1 { color: #f87171; } .t2 { color: #fbbf24; } .t3 { color: #34d399; } .t4 { color: #60a5fa; } .t0 { color: #cbd5e1; } .py-cloze { font-weight: 900; text-decoration: underline; background: rgba(212,175,106,0.22); border-radius: 4px; padding: 0 3px; } .spotlight { font-size: 20px; font-weight: 800; color: #e2c685; margin: 6px 0; } .pleco { font-size: 13px; color: #8fb89a; text-decoration: none; border: 1px solid rgba(143,184,154,0.4); border-radius: 999px; padding: 2px 8px; margin-left: 6px; } .tts-word { font-size: 13px; color: #a8b5ac; margin-top: 4px; } " +
                     ".meaning { font-size: 18px; color: #d6ded8; margin: 6px 0; } " +
                     ".hmm { font-size: 14px; color: #a8b5ac; font-style: italic; margin-top: 6px; }";

        JSONObject clozeModel = new JSONObject();
        clozeModel.put("id", MODEL_CLOZE_ID);
        clozeModel.put("name", "DragonMine Cloze");
        clozeModel.put("type", 1);
        clozeModel.put("mod", nowSec);
        clozeModel.put("usn", -1);
        clozeModel.put("sortf", 0);
        clozeModel.put("did", DECK_ID);
        clozeModel.put("css", css);
        clozeModel.put("latexPre", "");
        clozeModel.put("latexPost", "");
        clozeModel.put("req", new JSONArray("[[0,\"any\",[0]]]"));
        clozeModel.put("tags", new JSONArray());
        clozeModel.put("vers", new JSONArray());
        clozeModel.put("flds", makeFields(new String[]{"Text", "Image", "Pinyin", "Meaning", "HMM", "TTS", "BackImage", "TargetWord"}));
        JSONObject cTmpl = new JSONObject();
        cTmpl.put("name", "Cloze");
        cTmpl.put("ord", 0);
        cTmpl.put("qfmt", "<div class='sentence'>{{cloze:Text}}</div><div class='scene-img'>{{Image}}</div>");
        cTmpl.put("afmt", "<div class='sentence'>{{cloze:Text}}</div><hr id='answer'>{{#TargetWord}}<div class='spotlight'>{{TargetWord}} <a class='pleco' href='plecoapi://x-callback-url/s?q={{text:TargetWord}}'>&#x1F50D; Pleco</a></div>{{/TargetWord}}<div class='pinyin'>{{Pinyin}}</div><div id='dm-mean' class='meaning'>{{Meaning}}</div>{{#HMM}}<div class='hmm'>&#x1F3AC; {{HMM}}</div>{{/HMM}}<div class='scene-img'>{{BackImage}}</div>{{#TargetWord}}<div class='tts-word'>Word: {{tts zh_CN:TargetWord}}</div>{{/TargetWord}}{{#TTS}}<div class='tts'>Line: {{tts zh_CN:TTS}}</div>{{/TTS}}");
        cTmpl.put("bqfmt", "");
        cTmpl.put("bafmt", "");
        cTmpl.put("did", JSONObject.NULL);
        clozeModel.put("tmpls", new JSONArray().put(cTmpl));

        JSONObject dynModel = new JSONObject();
        dynModel.put("id", MODEL_DYN_ID);
        dynModel.put("name", "DragonMine Dynamic");
        dynModel.put("type", 0);
        dynModel.put("mod", nowSec);
        dynModel.put("usn", -1);
        dynModel.put("sortf", 0);
        dynModel.put("did", DECK_ID);
        dynModel.put("css", css);
        dynModel.put("latexPre", "");
        dynModel.put("latexPost", "");
        dynModel.put("req", new JSONArray("[[0,\"any\",[0]]]"));
        dynModel.put("tags", new JSONArray());
        dynModel.put("vers", new JSONArray());
        dynModel.put("flds", makeFields(new String[]{"SentencesJson", "Image", "Meaning", "HMM", "TTS", "BackImage", "TargetWord"}));
        JSONObject dTmpl = new JSONObject();
        dTmpl.put("name", "Rotating Recall");
        dTmpl.put("ord", 0);
        dTmpl.put("qfmt", "<div id='dm-raw' style='display:none'>{{SentencesJson}}</div><div id='dm-q' class='sentence'></div><div class='scene-img'>{{Image}}</div><script>(function(){try{var arr=JSON.parse(document.getElementById('dm-raw').textContent);var idx=Math.floor(Math.random()*arr.length);sessionStorage.setItem('dm_idx',idx);document.getElementById('dm-q').innerHTML=arr[idx].maskedHtml||arr[idx].plain;}catch(e){}})();</script>");
        dTmpl.put("afmt", "<div id='dm-raw' style='display:none'>{{SentencesJson}}</div><div id='dm-a' class='sentence'></div><div id='dm-spot' class='spotlight'></div><div id='dm-py' class='pinyin'></div><hr id='answer'><div class='meaning'>{{Meaning}}</div>{{#HMM}}<div class='hmm'>&#x1F3AC; {{HMM}}</div>{{/HMM}}<div class='scene-img'>{{BackImage}}</div>{{#TargetWord}}<div class='tts-word'>Word: {{tts zh_CN:TargetWord}}</div>{{/TargetWord}}{{#TTS}}<div class='tts'>Line: {{tts zh_CN:TTS}}</div>{{/TTS}}<script>(function(){try{var arr=JSON.parse(document.getElementById('dm-raw').textContent);var idx=parseInt(sessionStorage.getItem('dm_idx')||'0',10)%arr.length;document.getElementById('dm-a').innerHTML=arr[idx].revealHtml||arr[idx].plain;document.getElementById('dm-py').innerHTML=arr[idx].pinyinHtml||arr[idx].pinyin||'';if(arr[idx].hint){document.getElementById('dm-mean').textContent=arr[idx].hint;}var tw=arr[idx].targetWord||'';if(tw){document.getElementById('dm-spot').innerHTML=tw+' <a class=pleco href=plecoapi://x-callback-url/s?q='+encodeURIComponent(tw.split(' ')[0])+'>&#x1F50D; Pleco</a>';}}catch(e){}})();</script>");
        dTmpl.put("bqfmt", "");
        dTmpl.put("bafmt", "");
        dTmpl.put("did", JSONObject.NULL);
        dynModel.put("tmpls", new JSONArray().put(dTmpl));

        JSONObject models = new JSONObject();
        models.put(String.valueOf(MODEL_CLOZE_ID), clozeModel);
        models.put(String.valueOf(MODEL_DYN_ID), dynModel);

        JSONObject deck = new JSONObject();
        deck.put("id", DECK_ID);
        deck.put("name", deckName);
        deck.put("mod", nowSec);
        deck.put("usn", -1);
        deck.put("lrnToday", new JSONArray("[0,0]"));
        deck.put("revToday", new JSONArray("[0,0]"));
        deck.put("newToday", new JSONArray("[0,0]"));
        deck.put("timeToday", new JSONArray("[0,0]"));
        deck.put("collapsed", false);
        deck.put("browserCollapsed", false);
        deck.put("desc", "Mined with DragonMine");
        deck.put("dyn", 0);
        deck.put("conf", 1);
        deck.put("extendNew", 10);
        deck.put("extendRev", 50);
        JSONObject decks = new JSONObject();
        decks.put(String.valueOf(DECK_ID), deck);

        String conf = "{\"nextPos\":1,\"estTimes\":true,\"activeDecks\":[1],\"sortType\":\"noteFld\",\"timeLim\":0,\"sortBackwards\":false,\"addToCur\":true,\"curDeck\":1,\"newBury\":true,\"newSpread\":0,\"dueCounts\":true,\"curModel\":" + MODEL_CLOZE_ID + ",\"collapseTime\":1200}";
        String dconf = "{\"1\":{\"id\":1,\"name\":\"Default\",\"mod\":0,\"usn\":0,\"maxTaken\":60,\"autoplay\":true,\"timer\":0,\"replayq\":true,\"new\":{\"bury\":true,\"delays\":[1,10],\"initialFactor\":2500,\"ints\":[1,4,7],\"order\":1,\"perDay\":20},\"rev\":{\"bury\":true,\"ease4\":1.3,\"fuzz\":0.05,\"ivlFct\":1,\"maxIvl\":36500,\"minSpace\":1,\"perDay\":200},\"lapse\":{\"delays\":[10],\"leechAction\":0,\"leechFails\":8,\"minInt\":1,\"mult\":0}}}";

        db.execSQL("INSERT INTO col VALUES (1,?,?,?,?,0,0,0,?,?,?,?,'{}')", new Object[]{
            nowSec, nowMs, nowMs, 11, conf, models.toString(), decks.toString(), dconf
        });
    }

    private static JSONArray makeFields(String[] names) throws Exception {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < names.length; i++) {
            JSONObject f = new JSONObject();
            f.put("name", names[i]);
            f.put("ord", i);
            f.put("sticky", false);
            f.put("rtl", false);
            f.put("font", "Arial");
            f.put("size", 20);
            f.put("media", new JSONArray());
            arr.put(f);
        }
        return arr;
    }

    private static void insertNote(SQLiteDatabase db, long id, long mid, long mod, String flds, String sfld) throws Exception {
        String guid = UUID.randomUUID().toString().substring(0, 10);
        long csum = fieldChecksum(sfld);
        db.execSQL("INSERT INTO notes VALUES (?,?,?,?,?,?,?,?,?,0,'')", new Object[]{
            id, guid, mid, mod, -1, " dragonmine ", flds, sfld, csum
        });
    }

    private static void insertCard(SQLiteDatabase db, long id, long nid, long did, int ord, long mod, int due) {
        db.execSQL("INSERT INTO cards VALUES (?,?,?,?,?,?,0,0,?,0,0,0,0,0,0,0,0,'')", new Object[]{
            id, nid, did, ord, mod, -1, due
        });
    }

    private static long fieldChecksum(String data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] digest = md.digest(data.getBytes(StandardCharsets.UTF_8));
        long val = 0;
        for (int i = 0; i < 4; i++) {
            val = (val << 8) | (digest[i] & 0xFFL);
        }
        return val;
    }

    private static String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }

    private static void addToZip(ZipOutputStream zos, File file, String entryName) throws Exception {
        zos.putNextEntry(new ZipEntry(entryName));
        byte[] buf = new byte[8192];
        try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file))) {
            int len;
            while ((len = bis.read(buf)) > 0) {
                zos.write(buf, 0, len);
            }
        }
        zos.closeEntry();
    }

    private static void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        f.delete();
    }
}
