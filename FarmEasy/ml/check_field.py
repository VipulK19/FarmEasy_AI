"""Build an external spot-check set and evaluate the bundled models. Run from FarmEasy."""
import argparse
import json
import io
import os
import base64
import time
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from urllib.request import Request, urlopen
from urllib.parse import quote
from PIL import Image, ImageOps
from predict_disease import Pipeline, ASSETS, load_rgb, accepted

ROOT = Path("build/field")
REPO = "pratikkayal/PlantDoc-Dataset"
FRUIT = "sbartleman/fresh-and-rotten-fruit"
MAPPING = {"Apple Scab Leaf": 0, "Apple rust leaf": 2, "Apple leaf": 3,
           "Corn rust leaf": 8, "grape leaf black rot": 11,
           "Potato leaf early blight": 20, "Potato leaf late blight": 21,
           "Tomato Early blight leaf": 29, "Tomato leaf late blight": 30,
           "Tomato leaf": 37}


def get(url):
    with urlopen(Request(url, headers={"User-Agent": "FarmEasy-eval/1"}), timeout=35) as r:
        return r.read()


def fetch_pv(entry):
    folder = Path("build/pv")
    folder.mkdir(exist_ok=True, parents=True)
    path = folder / Path(entry).name
    if not path.exists():
        raw = get("https://raw.githubusercontent.com/spMohanty/PlantVillage-Dataset/master/" + quote(entry))
        Image.open(io.BytesIO(raw)).verify()
        path.write_bytes(raw)


def download(row):
    name, label, url = row
    path = ROOT / name
    if not path.exists():
        try:
            im = ImageOps.exif_transpose(Image.open(io.BytesIO(get(url)))).convert("RGB")
            im.thumbnail((768, 768))
            im.save(path, quality=82)
        except Exception as err:
            print(name, str(err))
            return None
    return dict(file=str(path), label=label, source=url)


def collect():
    ROOT.mkdir(parents=True, exist_ok=True)
    rows = []
    tree = json.loads(get(f"https://api.github.com/repos/{REPO}/git/trees/master?recursive=1"))
    labels = (ASSETS / "crop_disease_labels.txt").read_text().splitlines()
    for folder, idx in MAPPING.items():
        paths = sorted(x["path"] for x in tree["tree"] if x["path"].startswith(f"test/{folder}/"))
        for n, path in enumerate(paths[:3]):
            rows.append((f"leaf-{idx}-{n}.jpg", labels[idx],
                         f"https://raw.githubusercontent.com/{REPO}/master/{quote(path)}"))
    files = json.loads(get(f"https://huggingface.co/api/datasets/{FRUIT}"))["siblings"]
    for health in ("fresh", "rotten"):
        paths = sorted(x["rfilename"] for x in files if f"/test/{health}banana" in x["rfilename"].lower()
                       and x["rfilename"].lower().endswith((".jpg", ".jpeg", ".png")))
        for path in paths[:2]:
            name = Path(path).stem
            rows.append((f"banana-{name}.jpg", f"banana___{health}",
                         f"https://huggingface.co/datasets/{FRUIT}/resolve/main/{quote(path)}"))
    with ThreadPoolExecutor(6) as pool:
        samples = list(filter(None, pool.map(download, rows)))
    (ROOT / "samples.json").write_text(json.dumps(samples, indent=2))
    print(len(samples), "downloaded")


def metrics(pairs):
    labels = sorted(set(t for t, _ in pairs))
    sums = [0., 0., 0.]
    for label in labels:
        tp = pairs.count((label, label))
        predicted = sum(p == label for _, p in pairs)
        actual = sum(t == label for t, _ in pairs)
        for i, v in enumerate((tp / max(1, predicted), tp / actual, 2 * tp / (predicted + actual))):
            sums[i] += v
    n = len(pairs)
    return dict(n=n, accepted=sum(p is not None for _, p in pairs),
                accuracy=sum(t == p for t, p in pairs) / n,
                **dict(zip(("precision", "recall", "f1"), (v / len(labels) for v in sums))))


def assess_cloud(model, row):
    """Optional online test for public fixtures only. Does not write to personal history."""
    path = Path(row["file"])
    scores = model.router.scores(load_rgb(path, model.router.size))
    first, second = (-scores).argsort()[:2]
    route = model.router.labels[first] if accepted(scores[first], scores[second]) else None
    if route == "unknown":
        return {"status": "uncertain"}
    payload = dict(image=base64.b64encode(path.read_bytes()).decode(), language="English", route=route)
    if "label" in row["local"]:
        payload["local"] = row["local"]["label"].replace("___", " - ").replace("_", " ").replace(
            "(including sour)", "").replace(", bell", "").replace("  - ", " - ").strip()
    url = os.environ["SUPABASE_URL"].rstrip("/")
    if not url.startswith("https://") or not url.endswith(".supabase.co"):
        raise ValueError("Use the project's HTTPS origin")
    req = Request(url + "/functions/v1/crop-report", data=json.dumps(payload).encode(), headers={
        "Authorization": "Bearer " + os.environ["FARMEASY_USER_JWT"],
        "apikey": os.environ["SUPABASE_PUBLISHABLE_KEY"], "Content-Type": "application/json"})
    with urlopen(req, timeout=100) as response:
        return json.load(response)


def health_scores(samples):
    pairs, joint = [], []
    for row in samples:
        path = Path(row["file"]).with_suffix(".json")
        if not path.exists():
            continue
        result = json.loads(path.read_text(encoding="utf-8-sig"))
        crop, condition = row["label"].split("___")
        crop = crop.split("_")[0].lower()
        truth = "healthy" if condition in {"fresh", "healthy"} else "disease"
        pred = result["status"] if result["status"] != "uncertain" else None
        pairs.append((truth, pred))
        joint.append(pred == truth and result.get("crop") == crop)
    if pairs:
        print("Cached health checks", metrics(pairs), "crop+health correct", sum(joint))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--pv", type=Path, help="Directory containing test images")
    parser.add_argument("--download-pv", action="store_true", help="Fetch the included public test manifest")
    parser.add_argument("--manifest", type=Path, default=Path(__file__).with_name("pv_sample.txt"), help="PlantVillage paths (one per line)")
    parser.add_argument("--cloud", type=int, default=0, help="Send up to N public samples, consumes account quota")
    args = parser.parse_args()
    if args.download:
        collect()
    if args.download_pv:
        args.pv = Path("build/pv")
        with ThreadPoolExecutor(6) as pool:
            list(pool.map(fetch_pv, args.manifest.read_text().splitlines()))
    model = Pipeline()
    if args.pv:
        truth = {Path(p).name: Path(p).parent.name for p in args.manifest.read_text().splitlines()}
        pv = [(truth[f.name], model.predict(f).get("label")) for f in args.pv.rglob("*") if f.name in truth]
        print("PlantVillage", metrics(pv))
    if not (ROOT / "samples.json").exists():
        parser.exit(message="Use --download to prepare the field set.\n")
    samples = json.loads((ROOT / "samples.json").read_text())
    for row in samples:
        row["local"] = model.predict(row["file"])
    print("PlantDoc", metrics([(r["label"], r["local"].get("label")) for r in samples if "leaf-" in r["file"]]))
    (ROOT / "local.json").write_text(json.dumps(samples, indent=2))
    for i, sample in enumerate(samples[:max(0, args.cloud)]):
        if i:
            time.sleep(65)
        result = assess_cloud(model, sample)
        Path(sample["file"]).with_suffix(".json").write_text(json.dumps(result))
    health_scores(samples)
