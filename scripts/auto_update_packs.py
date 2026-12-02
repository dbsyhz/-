import hashlib
import io
import json
import re
import sys
import time
from pathlib import Path

from PIL import Image
from playwright.sync_api import sync_playwright

LIMBUSTRACK_PACKS_URL = "https://limbustrack.com/ko/theme-packs"
LIMBUSTRACK_GIFTS_URL = "https://limbustrack.com/ko/ego-gifts"
NAMUWIKI_MD8_URL = "https://namu.wiki/w/Limbus%20Company/%EA%B1%B0%EC%9A%B8%20%EB%8D%98%EC%A0%84/%EA%B1%B0%EC%9A%B8%20%EB%8D%98%EC%A0%84%208"
NAMUWIKI_PACK_GIFTS_URL = "https://namu.wiki/w/Limbus%20Company/%EA%B1%B0%EC%9A%B8%20%EB%8D%98%EC%A0%84/E.G.O%20%EA%B8%B0%ED%94%84%ED%8A%B8/%ED%8A%B9%EC%A0%95%20%ED%85%8C%EB%A7%88%ED%8C%A9%20%EC%A0%84%EC%9A%A9%20%EA%B8%B0%ED%94%84%ED%8A%B8"

PACKS_JSON_PATH = Path("app/src/main/assets/LimbusOverlay/packs.json")
ICONS_DIR = Path("app/src/main/assets/LimbusOverlay/icons")
PACK_ICONS_DIR = Path("app/src/main/assets/LimbusOverlay/pack_icons")


def safe_filename(name: str) -> str:
    return re.sub(r'[\\/:*?"<>|]', "_", name).strip()


def norm(text: str) -> str:
    return re.sub(r"""[\s·•.,:;'"!?()\[\]\-_]""", "", text or "").lower()


def stable_id(prefix: str, name: str) -> str:
    digest = hashlib.sha1(name.encode("utf-8")).hexdigest()[:8]
    return f"{prefix}_{digest}"


def scroll_full_page(page, step=800, delay=0.12):
    total_h = page.evaluate("() => document.body.scrollHeight") or 14000
    for y in range(0, total_h + 1000, step):
        page.evaluate(f"window.scrollTo(0, {y})")
        time.sleep(delay)
    time.sleep(1.2)


JS_MATCH_GIFTS_ON_PAGE = r"""(giftSpecs) => {
    function norm(s) {
        return (s || '').replace(/[\s·•.,:;'"!?()\[\]\-_]/g, '').toLowerCase();
    }
    document.querySelectorAll('details:not([open])').forEach(d => d.setAttribute('open', ''));
    document.querySelectorAll('.wiki-folding').forEach(el => {
        el.querySelectorAll('dd, .wiki-folding-content').forEach(c => { c.style.display = 'block'; });
    });

    const entries = [];
    for (const sp of giftSpecs) {
        for (const n of [sp.name, ...(sp.aliases || [])]) {
            const nn = norm(n);
            if (nn.length >= 2) entries.push({ nn, name: sp.name });
        }
    }
    entries.sort((a, b) => b.nn.length - a.nn.length);

    function matchGift(text) {
        const nt = norm(text);
        if (!nt) return null;
        for (const e of entries) if (nt === e.nn) return e.name;
        for (const e of entries) if (nt.includes(e.nn)) return e.name;
        return null;
    }

    function getImgUrl(img) {
        let u = img.getAttribute('data-src') || img.getAttribute('data-original') || img.currentSrc || img.src || '';
        if (!u || u.startsWith('data:')) return '';
        if (u.startsWith('//')) u = 'https:' + u;
        if (u.startsWith('/')) u = window.location.origin + u;
        return u;
    }

    const best = {};
    function record(giftName, url, score) {
        if (!giftName || !url) return;
        if (!best[giftName] || score > best[giftName].score) {
            best[giftName] = { url, score };
        }
    }

    // 1) img alt/title 직접 매칭 및 인접 요소 텍스트 매칭
    for (const img of document.querySelectorAll('img')) {
        const url = getImgUrl(img);
        if (!url) continue;
        const rect = img.getBoundingClientRect();
        const w = img.naturalWidth || rect.width || 0;
        const h = img.naturalHeight || rect.height || 0;
        if (w < 24 || h < 24) continue;
        // 세로로 아주 긴 팩 커버 이미지는 기프트 아이콘 후보에서 제외
        if (h > w * 1.25) continue;

        const alt = (img.getAttribute('alt') || img.getAttribute('title') || '').trim();
        const byAlt = matchGift(alt);
        if (byAlt) {
            record(byAlt, url, 150 + Math.min(30, (w * h) / 500));
            continue;
        }

        const parent = img.closest('td, li, button, a, figure, [class*="gift"], [class*="item"], [class*="card"]');
        if (parent) {
            const pText = (parent.innerText || '').trim();
            if (pText.length <= 60) {
                const byParent = matchGift(pText);
                if (byParent) {
                    const squareBonus = (Math.abs(w - h) <= Math.max(w, h) * 0.25) ? 40 : 0;
                    record(byParent, url, 80 + squareBonus + Math.min(20, (w * h) / 600));
                }
            }
        }
    }

    // 2) 나무위키 표(tr/td): 기프트 이름 셀과 같은 행의 정사각형 아이콘 매칭
    for (const cell of document.querySelectorAll('td, th')) {
        const txt = (cell.innerText || '').trim();
        if (!txt || txt.length > 50) continue;
        const matched = matchGift(txt);
        if (!matched) continue;
        const row = cell.closest('tr');
        const imgs = [...cell.querySelectorAll('img'), ...(row ? row.querySelectorAll('img') : [])];
        for (const img of imgs) {
            const url = getImgUrl(img);
            if (!url) continue;
            const rect = img.getBoundingClientRect();
            const w = img.naturalWidth || rect.width || 0;
            const h = img.naturalHeight || rect.height || 0;
            if (w < 28 || h < 28 || h > w * 1.25) continue;
            const score = 90 + (Math.abs(w - h) <= Math.max(w, h) * 0.2 ? 30 : 0);
            record(matched, url, score);
        }
    }

    const out = {};
    for (const [k, v] of Object.entries(best)) out[k] = v.url;
    return out;
}"""


def scrape_all(existing_packs):
    """GitHub Actions 서버에서 테마팩 커버 이미지와 에고기프트 아이콘을 모두 자동 수집합니다."""
    pack_specs = [
        {"name": p["pack_name"], "aliases": p.get("aliases", [])}
        for p in existing_packs
        if p.get("pack_name")
    ]
    gift_specs = []
    seen_gift_names = set()
    for p in existing_packs:
        for g in p.get("gifts", []):
            gn = (g.get("name") or "").strip()
            if gn and gn not in seen_gift_names:
                seen_gift_names.add(gn)
                fname = Path(g.get("icon") or f"icons/{safe_filename(gn)}.png").name
                gift_specs.append({"name": gn, "aliases": g.get("aliases", []), "filename": fname})

    existing_icons = {f.name for f in ICONS_DIR.glob("*.png")} if ICONS_DIR.exists() else set()
    existing_pack_icons = {f.name for f in PACK_ICONS_DIR.glob("*.png")} if PACK_ICONS_DIR.exists() else set()

    icon_bytes = {}
    pack_image_bytes = {}
    scraped = []

    def fetch_missing_gifts_from_current_page(context, page, label):
        missing = [
            g for g in gift_specs
            if g["filename"] not in existing_icons and g["filename"] not in icon_bytes
        ]
        if not missing:
            return
        matched_map = page.evaluate(JS_MATCH_GIFTS_ON_PAGE, missing)
        print(f"[{label}] Matched {len(matched_map)} missing gift icons")
        for g in missing:
            u = matched_map.get(g["name"])
            if not u:
                continue
            try:
                resp = context.request.get(u, timeout=15000)
                if resp.ok:
                    icon_bytes[g["filename"]] = resp.body()
            except Exception:
                pass

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True)
        context = browser.new_context(
            viewport={"width": 1440, "height": 900},
            user_agent=(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
            ),
        )
        page = context.new_page()

        # 1) LimbusTrack 테마팩 페이지 (팩 정보 + 팩 커버 + 전용 기프트 아이콘)
        try:
            print(f"[1/4] Visiting {LIMBUSTRACK_PACKS_URL}")
            page.goto(LIMBUSTRACK_PACKS_URL, wait_until="networkidle", timeout=60000)
            time.sleep(2.0)
            scroll_full_page(page)

            scraped = page.evaluate(
                r"""(packSpecs) => {
                    function norm(s) {
                        return (s || '').replace(/[\s·•.,:;'"!?()\[\]\-_]/g, '').toLowerCase();
                    }
                    const knownEntries = [];
                    for (const sp of packSpecs) {
                        for (const n of [sp.name, ...(sp.aliases || [])]) {
                            const nn = norm(n);
                            if (nn.length >= 2) knownEntries.push({ nn, name: sp.name });
                        }
                    }
                    knownEntries.sort((a, b) => b.nn.length - a.nn.length);
                    function resolveKnown(text) {
                        const nt = norm(text);
                        if (!nt) return null;
                        for (const e of knownEntries) if (nt === e.nn) return e.name;
                        for (const e of knownEntries) if (nt.includes(e.nn)) return e.name;
                        return null;
                    }
                    function extractBgUrl(el) {
                        const bg = window.getComputedStyle(el).backgroundImage || '';
                        const m = bg.match(/url\(["']?([^"')]+)["']?\)/i);
                        if (!m) return '';
                        let u = m[1];
                        if (!u || u.startsWith('data:')) return '';
                        if (u.startsWith('/')) u = window.location.origin + u;
                        return u;
                    }

                    const packs = [];
                    const cards = document.querySelectorAll('article, [class*="card"], [class*="pack"], section > div > div');
                    const seenPack = new Set();

                    for (const card of cards) {
                        const heading = card.querySelector('h2, h3, h4, [class*="title"], [class*="name"]');
                        if (!heading) continue;
                        const rawName = (heading.innerText || '').trim().split('\n')[0].trim();
                        if (!rawName || rawName.length < 2 || rawName.length > 40) continue;
                        const packName = resolveKnown(rawName) || rawName;
                        if (seenPack.has(packName)) continue;

                        const cardText = card.innerText || '';
                        const floorMatches = [...cardText.matchAll(/(\d{1,2})\s*층/g)]
                            .map(m => parseInt(m[1], 10))
                            .filter(n => n >= 1 && n <= 15);
                        const floors = [...new Set(floorMatches)].sort((a, b) => a - b);

                        const gifts = [];
                        const seenGift = new Set();
                        let packImageUrl = '';
                        let bestScore = -1;

                        for (const el of [card, ...card.querySelectorAll('div, figure, header, a')]) {
                            const bgUrl = extractBgUrl(el);
                            if (!bgUrl) continue;
                            const rect = el.getBoundingClientRect();
                            if (rect.width >= 60 && rect.height >= 60) {
                                const score = (rect.height > rect.width ? 90 : 50) + Math.min(40, (rect.width * rect.height) / 3000);
                                if (score > bestScore) {
                                    bestScore = score;
                                    packImageUrl = bgUrl;
                                }
                            }
                        }

                        for (const img of card.querySelectorAll('img')) {
                            let src = img.currentSrc || img.src || img.getAttribute('data-src') || '';
                            if (!src || src.startsWith('data:')) continue;
                            if (src.startsWith('/')) src = window.location.origin + src;
                            const alt = (img.getAttribute('alt') || img.getAttribute('title') || '').trim();
                            const rect = img.getBoundingClientRect();
                            const w = img.naturalWidth || rect.width || 0;
                            const h = img.naturalHeight || rect.height || 0;

                            const isPackCoverByAlt = alt && (norm(alt) === norm(packName) || norm(alt) === norm(rawName));
                            const isPackCoverByUrl = /pack|theme|card|banner|cover|floor/i.test(src) && !/gift|ego/i.test(src);
                            const isPortrait = (w >= 50 && h >= 60 && h > w * 1.08);

                            if (isPackCoverByAlt || isPackCoverByUrl || isPortrait) {
                                const score = (isPackCoverByAlt ? 120 : 0) + (isPortrait ? 85 : 25) + (isPackCoverByUrl ? 40 : 0) + Math.min(40, (w * h) / 2500);
                                if (score > bestScore) {
                                    bestScore = score;
                                    packImageUrl = src;
                                }
                                continue;
                            }

                            if (!alt || alt.length < 2 || alt.length > 40) continue;
                            if (/로고|배너|아이콘|층|난이도|노말|하드|익스트림/i.test(alt)) continue;
                            if (seenGift.has(alt)) continue;
                            seenGift.add(alt);
                            gifts.push({ name: alt, icon_url: src });
                        }

                        if (gifts.length > 0 || floors.length > 0 || packImageUrl) {
                            seenPack.add(packName);
                            packs.push({ pack_name: packName, floors, gifts, pack_image_url: packImageUrl });
                        }
                    }
                    return packs;
                }""",
                pack_specs,
            )

            print(f"[LimbusTrack Packs] Found {len(scraped)} packs")
            for pack in scraped:
                p_fname = f"{safe_filename(pack['pack_name'])}.png"
                if pack.get("pack_image_url") and p_fname not in existing_pack_icons and p_fname not in pack_image_bytes:
                    try:
                        resp = context.request.get(pack["pack_image_url"], timeout=15000)
                        if resp.ok:
                            pack_image_bytes[p_fname] = resp.body()
                    except Exception:
                        pass

                for g in pack.get("gifts", []):
                    fname = f"{safe_filename(g['name'])}.png"
                    if fname not in existing_icons and g.get("icon_url") and fname not in icon_bytes:
                        try:
                            resp = context.request.get(g["icon_url"], timeout=15000)
                            if resp.ok:
                                icon_bytes[fname] = resp.body()
                        except Exception:
                            pass

            # 일반 DOM 기프트 매칭도 추가 수행
            fetch_missing_gifts_from_current_page(context, page, "LimbusTrack Packs DOM")
        except Exception as e:
            print(f"[LimbusTrack Packs] Error: {e}")

        # 2) LimbusTrack 에고기프트 전체 페이지 (누락된 에고기프트 아이콘 추가 수집)
        missing_gifts_now = [
            g for g in gift_specs
            if g["filename"] not in existing_icons and g["filename"] not in icon_bytes
        ]
        if missing_gifts_now:
            try:
                print(f"[2/4] Visiting {LIMBUSTRACK_GIFTS_URL} for {len(missing_gifts_now)} remaining gifts...")
                resp = page.goto(LIMBUSTRACK_GIFTS_URL, wait_until="networkidle", timeout=40000)
                if resp and resp.ok:
                    time.sleep(1.8)
                    scroll_full_page(page)
                    fetch_missing_gifts_from_current_page(context, page, "LimbusTrack Gifts")
            except Exception as e:
                print(f"[LimbusTrack Gifts] Skipped ({e})")

        # 3) 나무위키 거울 던전 8 (누락된 팩 커버 이미지 폴백)
        missing_packs = [
            sp for sp in pack_specs
            if f"{safe_filename(sp['name'])}.png" not in existing_pack_icons
            and f"{safe_filename(sp['name'])}.png" not in pack_image_bytes
        ]
        if missing_packs:
            try:
                print(f"[3/4] Trying NamuWiki MD8 for {len(missing_packs)} remaining pack covers...")
                page.goto(NAMUWIKI_MD8_URL, wait_until="domcontentloaded", timeout=25000)
                time.sleep(2.5)
                title = (page.title() or "").lower()
                if "just a moment" in title or "cloudflare" in title:
                    print("[NamuWiki MD8] Cloudflare challenge detected — skipping safely.")
                else:
                    scroll_full_page(page, step=900, delay=0.1)
                    namu_map = page.evaluate(
                        r"""(specs) => {
                            function norm(s) {
                                return (s || '').replace(/[\s·•.,:;'"!?()\[\]\-_]/g, '').toLowerCase();
                            }
                            const entries = [];
                            for (const sp of specs) {
                                for (const n of [sp.name, ...(sp.aliases || [])]) {
                                    const nn = norm(n);
                                    if (nn.length >= 2) entries.push({ nn, name: sp.name });
                                }
                            }
                            entries.sort((a, b) => b.nn.length - a.nn.length);
                            function matchPack(t) {
                                const nt = norm(t);
                                if (!nt) return null;
                                for (const e of entries) if (nt === e.nn) return e.name;
                                for (const e of entries) if (nt.includes(e.nn)) return e.name;
                                return null;
                            }
                            const best = {};
                            for (const cell of document.querySelectorAll('td, th')) {
                                const txt = (cell.innerText || '').trim();
                                if (!txt || txt.length > 80) continue;
                                const matched = matchPack(txt);
                                if (!matched) continue;
                                const row = cell.closest('tr');
                                const imgs = [...cell.querySelectorAll('img'), ...(row ? row.querySelectorAll('img') : [])];
                                for (const img of imgs) {
                                    let u = img.getAttribute('data-src') || img.getAttribute('data-original') || img.currentSrc || img.src || '';
                                    if (!u || u.startsWith('data:')) continue;
                                    if (u.startsWith('//')) u = 'https:' + u;
                                    const alt = (img.getAttribute('alt') || img.getAttribute('title') || '').trim();
                                    if (/portrait_|보스|죄악/i.test(alt)) continue;
                                    const rect = img.getBoundingClientRect();
                                    const w = img.naturalWidth || rect.width || 0;
                                    const h = img.naturalHeight || rect.height || 0;
                                    if (w < 40 || h < 50 || h <= w) continue;
                                    const score = (h / Math.max(1, w)) * 50 + Math.min(40, (w * h) / 2500);
                                    if (!best[matched] || score > best[matched].score) {
                                        best[matched] = { url: u, score };
                                    }
                                }
                            }
                            const out = {};
                            for (const [k, v] of Object.entries(best)) out[k] = v.url;
                            return out;
                        }""",
                        missing_packs,
                    )
                    print(f"[NamuWiki MD8] Matched {len(namu_map)} additional pack covers")
                    for sp in missing_packs:
                        u = namu_map.get(sp["name"])
                        if not u:
                            continue
                        p_fname = f"{safe_filename(sp['name'])}.png"
                        try:
                            resp = context.request.get(u, timeout=15000)
                            if resp.ok:
                                pack_image_bytes[p_fname] = resp.body()
                        except Exception:
                            pass
            except Exception as e:
                print(f"[NamuWiki MD8] Skipped ({e})")

        # 4) 나무위키 특정 테마팩 전용 기프트 (누락된 에고기프트 아이콘 폴백)
        missing_gifts_final = [
            g for g in gift_specs
            if g["filename"] not in existing_icons and g["filename"] not in icon_bytes
        ]
        if missing_gifts_final:
            try:
                print(f"[4/4] Trying NamuWiki Pack Gifts for {len(missing_gifts_final)} remaining gift icons...")
                page.goto(NAMUWIKI_PACK_GIFTS_URL, wait_until="domcontentloaded", timeout=25000)
                time.sleep(2.5)
                title = (page.title() or "").lower()
                if "just a moment" in title or "cloudflare" in title:
                    print("[NamuWiki Gifts] Cloudflare challenge detected — skipping safely.")
                else:
                    scroll_full_page(page, step=900, delay=0.1)
                    fetch_missing_gifts_from_current_page(context, page, "NamuWiki Gifts")
            except Exception as e:
                print(f"[NamuWiki Gifts] Skipped ({e})")

        browser.close()
    return scraped, icon_bytes, pack_image_bytes


def main():
    if not PACKS_JSON_PATH.exists():
        print("packs.json not found")
        sys.exit(1)

    ICONS_DIR.mkdir(parents=True, exist_ok=True)
    PACK_ICONS_DIR.mkdir(parents=True, exist_ok=True)
    data = json.loads(PACKS_JSON_PATH.read_text(encoding="utf-8"))
    existing_packs = data.get("packs", [])
    pack_by_norm = {norm(p["pack_name"]): p for p in existing_packs}

    scraped_packs, icon_bytes, pack_image_bytes = scrape_all(existing_packs)

    changed = False
    added_packs = 0
    added_gifts = 0
    added_icons = 0
    added_pack_icons = 0

    for sp in scraped_packs:
        p_name = sp["pack_name"].strip()
        p_norm = norm(p_name)
        if not p_norm:
            continue

        if p_norm not in pack_by_norm:
            new_pack = {
                "pack_id": stable_id("pack", p_name),
                "pack_name": p_name,
                "aliases": [],
                "floors": sp.get("floors") or [1, 2, 3, 4, 5],
                "gifts": [],
                "pack_image": f"pack_icons/{safe_filename(p_name)}.png",
            }
            for g in sp.get("gifts", []):
                g_name = g["name"].strip()
                new_pack["gifts"].append(
                    {
                        "id": stable_id("gift", g_name),
                        "name": g_name,
                        "aliases": [],
                        "tier": 2,
                        "icon": f"icons/{safe_filename(g_name)}.png",
                    }
                )
                added_gifts += 1
            existing_packs.append(new_pack)
            pack_by_norm[p_norm] = new_pack
            added_packs += 1
            changed = True
        else:
            target_pack = pack_by_norm[p_norm]
            existing_gift_norms = {norm(g["name"]) for g in target_pack.get("gifts", [])}
            for g in sp.get("gifts", []):
                g_name = g["name"].strip()
                if norm(g_name) and norm(g_name) not in existing_gift_norms:
                    target_pack.setdefault("gifts", []).append(
                        {
                            "id": stable_id("gift", g_name),
                            "name": g_name,
                            "aliases": [],
                            "tier": 2,
                            "icon": f"icons/{safe_filename(g_name)}.png",
                        }
                    )
                    existing_gift_norms.add(norm(g_name))
                    added_gifts += 1
                    changed = True

    for fname, raw in icon_bytes.items():
        out_path = ICONS_DIR / fname
        if out_path.exists():
            continue
        try:
            img = Image.open(io.BytesIO(raw)).convert("RGBA")
            if img.width < 24 or img.height < 24:
                continue
            img.thumbnail((128, 128), Image.Resampling.LANCZOS)
            img.save(out_path, format="PNG", optimize=True)
            added_icons += 1
            changed = True
        except Exception as e:
            print(f"Failed saving icon {fname}: {e}")

    for fname, raw in pack_image_bytes.items():
        out_path = PACK_ICONS_DIR / fname
        if out_path.exists():
            continue
        try:
            img = Image.open(io.BytesIO(raw)).convert("RGBA")
            if img.width < 40 or img.height < 40:
                continue
            img.thumbnail((240, 360), Image.Resampling.LANCZOS)
            img.save(out_path, format="PNG", optimize=True)
            added_pack_icons += 1
            changed = True
        except Exception as e:
            print(f"Failed saving pack icon {fname}: {e}")

    saved_pack_files = {f.name for f in PACK_ICONS_DIR.glob("*.png")}
    saved_gift_files = {f.name for f in ICONS_DIR.glob("*.png")}
    total_unique_gifts = len({g["name"] for p in existing_packs for g in p.get("gifts", [])})

    for p in existing_packs:
        expected = f"{safe_filename(p['pack_name'])}.png"
        if expected in saved_pack_files and p.get("pack_image") != f"pack_icons/{expected}":
            p["pack_image"] = f"pack_icons/{expected}"
            changed = True

    if changed:
        data["version"] = int(data.get("version", 4)) + 1
        PACKS_JSON_PATH.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
        print(
            f"Updated packs.json to v{data['version']} "
            f"(+{added_packs} packs, +{added_gifts} gifts, +{added_icons} icons, +{added_pack_icons} pack_icons) | "
            f"Total: icons={len(saved_gift_files)}/{total_unique_gifts}, pack_icons={len(saved_pack_files)}/{len(existing_packs)}"
        )
    else:
        print(
            f"No changes. Total: icons={len(saved_gift_files)}/{total_unique_gifts}, "
            f"pack_icons={len(saved_pack_files)}/{len(existing_packs)}"
        )


if __name__ == "__main__":
    main()
