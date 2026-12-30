import re, sys, json, time
import urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor, as_completed

M3U = "interface_remote.m3u"
TIMEOUT = 10
WORKERS = 40

def parse(path):
    channels = []
    with open(path, "r", encoding="utf-8", errors="replace") as f:
        lines = f.readlines()
    i = 0
    n = len(lines)
    while i < n:
        line = lines[i].strip()
        if line.startswith("#EXTINF"):
            m = re.search(r'group-title="([^"]*)"', line)
            grp = m.group(1) if m else ""
            name = line.split(",", 1)[1].strip() if "," in line else ""
            url = ""
            j = i + 1
            while j < n:
                nxt = lines[j].strip()
                if nxt and not nxt.startswith("#"):
                    url = nxt
                    break
                if nxt.startswith("#EXTINF"):
                    break
                j += 1
            if url:
                channels.append({"name": name, "group": grp, "url": url})
            i = j
        else:
            i += 1
    return channels

def build_opener():
    handler = urllib.request.ProxyHandler({})
    return urllib.request.build_opener(handler)

OPENER = build_opener()

def check(ch):
    url = ch["url"]
    t0 = time.time()
    result = {"name": ch["name"], "group": ch["group"], "url": url,
              "ok": False, "status": None, "final": "", "ms": 0, "err": ""}
    try:
        req = urllib.request.Request(url, headers={
            "User-Agent": "Mozilla/5.0 (channel-check)",
            "Accept": "*/*",
        })
        with OPENER.open(req, timeout=TIMEOUT) as r:
            status = r.getcode()
            final = r.geturl()
            head = r.read(2048)
            result["status"] = status
            result["final"] = final
            result["ms"] = int((time.time() - t0) * 1000)
            if status == 200 and len(head) > 0:
                s = head.decode("utf-8", errors="replace").strip().lower()
                if "error" in s and len(head) < 300:
                    result["err"] = "error-page"
                else:
                    result["ok"] = True
            else:
                result["err"] = f"http-{status}-empty"
    except urllib.error.HTTPError as e:
        result["status"] = e.code
        result["ms"] = int((time.time() - t0) * 1000)
        result["err"] = f"HTTPError {e.code}"
    except urllib.error.URLError as e:
        result["ms"] = int((time.time() - t0) * 1000)
        result["err"] = f"URLError {e.reason}"
    except Exception as e:
        result["ms"] = int((time.time() - t0) * 1000)
        result["err"] = f"{type(e).__name__}: {e}"
    return result

def main():
    channels = parse(M3U)
    print(f"总频道数: {len(channels)}", flush=True)
    from collections import Counter
    gc = Counter(c["group"] for c in channels)
    print(f"分组数: {len(gc)}", flush=True)
    for g, c in gc.most_common(10):
        print(f"  {c:4d}  {g}", flush=True)

    results = []
    t0 = time.time()
    done = 0
    with ThreadPoolExecutor(max_workers=WORKERS) as ex:
        futs = {ex.submit(check, c): c for c in channels}
        for fut in as_completed(futs):
            results.append(fut.result())
            done += 1
            if done % 100 == 0 or done == len(channels):
                ok = sum(1 for r in results if r["ok"])
                print(f"  进度 {done}/{len(channels)}  有效={ok}  失效={done-ok}  用时={int(time.time()-t0)}s", flush=True)

    ok = [r for r in results if r["ok"]]
    bad = [r for r in results if not r["ok"]]
    print("\n========== 检测结果 ==========", flush=True)
    print(f"总数: {len(results)}  有效: {len(ok)}  失效: {len(bad)}  "
          f"有效率: {len(ok)/len(results)*100:.1f}%  总耗时: {int(time.time()-t0)}s", flush=True)

    err_counter = Counter(r["err"].split(" ")[0] if r["err"] else "unknown" for r in bad)
    print("\n失效原因分布:", flush=True)
    for e, c in err_counter.most_common():
        print(f"  {c:4d}  {e}", flush=True)

    with open("channel_check_result.json", "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=1)

    with open("channel_invalid.txt", "w", encoding="utf-8") as f:
        f.write(f"失效频道列表 (共 {len(bad)} 个)\n")
        f.write("=" * 80 + "\n")
        for r in sorted(bad, key=lambda x: (x["group"], x["name"])):
            f.write(f"[{r['group']}] {r['name']}\n  URL: {r['url']}\n")
            if r["final"] and r["final"] != r["url"]:
                f.write(f"  -> {r['final']}\n")
            f.write(f"  原因: {r['err']} (状态={r['status']}, {r['ms']}ms)\n\n")

    print("\n已输出: channel_check_result.json / channel_invalid.txt", flush=True)

main()