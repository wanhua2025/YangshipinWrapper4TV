import json, os, sys, tarfile, tempfile, shutil, gzip
import urllib.request

REPO = "akiralereal/iptv"
TAG = "latest"
ARCH = sys.argv[1] if len(sys.argv) > 1 else "amd64"
OUT = sys.argv[2] if len(sys.argv) > 2 else "iptv-amd64.tar"
REG = "https://registry-1.docker.io/v2"

def get_token():
    url = f"https://auth.docker.io/token?service=registry.docker.io&scope=repository:{REPO}:pull"
    with urllib.request.urlopen(url, timeout=60) as r:
        return json.loads(r.read())["token"]

def mkreq(url, token, accept=None):
    h = {"Authorization": f"Bearer {token}"}
    if accept:
        h["Accept"] = accept
    return urllib.request.Request(url, headers=h)

def short(d):
    return d.split(":", 1)[1]

def download_blob(digest, dest, token, decompress):
    url = f"{REG}/{REPO}/blobs/{digest}"
    r = urllib.request.urlopen(mkreq(url, token), timeout=600)
    try:
        if decompress:
            with open(dest, "wb") as out:
                with gzip.GzipFile(fileobj=r) as gz:
                    while True:
                        chunk = gz.read(1024 * 1024)
                        if not chunk:
                            break
                        out.write(chunk)
        else:
            with open(dest, "wb") as out:
                while True:
                    chunk = r.read(1024 * 1024)
                    if not chunk:
                        break
                    out.write(chunk)
    finally:
        r.close()

def main():
    token = get_token()
    accept = ("application/vnd.oci.image.index.v1+json, "
              "application/vnd.docker.distribution.manifest.list.v2+json, "
              "application/vnd.oci.image.manifest.v1+json, "
              "application/vnd.docker.distribution.manifest.v2+json")
    with urllib.request.urlopen(mkreq(f"{REG}/{REPO}/manifests/{TAG}", token, accept), timeout=60) as r:
        index = json.loads(r.read())

    if "manifests" in index:
        target = None
        for m in index["manifests"]:
            p = m.get("platform", {})
            if p.get("os") == "linux" and p.get("architecture") == ARCH and not m.get("annotations"):
                target = m
                break
        if not target:
            raise SystemExit(f"未找到 linux/{ARCH} 架构的清单")
        sub = target["digest"]
        with urllib.request.urlopen(mkreq(f"{REG}/{REPO}/manifests/{sub}", token, accept), timeout=60) as r:
            manifest = json.loads(r.read())
        print(f"选中架构 linux/{ARCH}, 子清单: {sub}")
    else:
        manifest = index

    config = manifest["config"]
    layers = [l for l in manifest["layers"] if "+gzip" in l.get("mediaType", "") or l.get("mediaType", "").endswith("tar")]
    print(f"配置层: {config['digest']} ({config['size']} B)")
    print(f"文件系统层数: {len(layers)}")

    tmpdir = tempfile.mkdtemp()
    try:
        files = []
        cfg_name = short(config["digest"]) + ".json"
        download_blob(config["digest"], os.path.join(tmpdir, cfg_name), token, decompress=False)
        files.append(cfg_name)

        layer_names = []
        for i, layer in enumerate(layers):
            ln = short(layer["digest"]) + ".tar"
            need = "gzip" in layer.get("mediaType", "")
            print(f"[{i+1}/{len(layers)}] 下载 {layer['digest']} ({layer['size']} B, gzip={need})")
            download_blob(layer["digest"], os.path.join(tmpdir, ln), token, decompress=need)
            layer_names.append(ln)
            files.append(ln)

        mj = [{"Config": cfg_name, "RepoTags": [f"{REPO}:{TAG}"], "Layers": layer_names}]
        with open(os.path.join(tmpdir, "manifest.json"), "w", encoding="utf-8") as f:
            json.dump(mj, f)
        files.append("manifest.json")

        repos = {REPO: {TAG: short(layers[-1]["digest"])}}
        with open(os.path.join(tmpdir, "repositories"), "w", encoding="utf-8") as f:
            json.dump(repos, f)
        files.append("repositories")

        out_path = os.path.abspath(OUT)
        with tarfile.open(out_path, "w") as tar:
            for fn in files:
                tar.add(os.path.join(tmpdir, fn), arcname=fn)
        print("================================")
        print(f"完成: {out_path}")
        print(f"大小: {os.path.getsize(out_path)/1024/1024:.2f} MB")
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)

main()