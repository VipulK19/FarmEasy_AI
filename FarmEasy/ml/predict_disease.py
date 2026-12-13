"""Run the two Android TFLite exports on a photo and print a JSON assessment."""
import argparse
import json
import os
import sys
from pathlib import Path
from urllib.error import URLError
from urllib.request import Request, urlopen

import numpy as np
from PIL import Image, ImageOps

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
THRESHOLD = 0.65
MARGIN = 0.15


def load_rgb(path, size):
    with Image.open(path) as source:
        rgb = ImageOps.exif_transpose(source).convert("RGB")
        # Pixel-center bilinear sampling matches the training loader's unfiltered downscale.
        resized = rgb.transform((size, size), Image.Transform.AFFINE,
                                (rgb.width / size, 0, 0, 0, rgb.height / size, 0),
                                Image.Resampling.BILINEAR)
        return np.asarray(resized, dtype=np.float32)


class Model:
    def __init__(self, assets, model, labels):
        try:
            from ai_edge_litert.interpreter import Interpreter
        except ImportError:
            from tensorflow.lite.python.interpreter import Interpreter
        self.engine = Interpreter(model_path=str(assets / model), num_threads=2)
        self.engine.allocate_tensors()
        self.input, = self.engine.get_input_details()
        self.output, = self.engine.get_output_details()
        self.labels = (assets / labels).read_text(encoding="utf-8").splitlines()
        batch, self.size, width, channels = self.input["shape"]
        if ((batch, width, channels) != (1, self.size, 3)
                or tuple(self.output["shape"]) != (1, len(self.labels))
                or self.input["dtype"] != np.float32 or self.output["dtype"] != np.float32
                or len(set(self.labels)) != len(self.labels)):
            raise ValueError(f"Incompatible model and labels: {model}")

    def scores(self, rgb):
        self.engine.set_tensor(self.input["index"], rgb[None])
        self.engine.invoke()
        scores = self.engine.get_tensor(self.output["index"])[0]
        if (not np.isfinite(scores).all() or np.any((scores < 0) | (scores > 1))
                or not np.isclose(scores.sum(), 1, atol=1e-3)):
            raise ValueError("Expected finite softmax scores")
        return scores


def accepted(best, runner_up):
    return best >= THRESHOLD and best - runner_up >= MARGIN


class Pipeline:
    def __init__(self, assets=ASSETS):
        self.router = Model(assets, "crop_image_router.tflite", "crop_image_router_labels.txt")
        self.disease = Model(assets, "crop_disease_model.tflite", "crop_disease_labels.txt")
        self.leaves = np.array([s.startswith("leaf:") for s in self.router.labels])

    def predict(self, path):
        rgb = load_rgb(path, self.router.size)
        if np.all(rgb == rgb[0, 0]):
            return {"status": "uncertain", "reason": "uniform image"}
        routes = self.router.scores(rgb)
        best, second = np.argsort(-routes)[:2]
        route = self.router.labels[best]
        route_pct = round(float(routes[best]) * 100, 1)
        if route.startswith("produce:") and accepted(routes[best], routes[second]):
            return {"status": "uncertain", "crop": route[8:], "router_confidence_pct": route_pct,
                    "reason": "Produce identity only. Requires visual health assessment."}
        if not self.leaves[best] or not accepted(routes[self.leaves].sum(), routes[~self.leaves].max()):
            return {"status": "uncertain", "reason": "image routing", "router_confidence_pct": route_pct}
        scores = self.disease.scores(load_rgb(path, self.disease.size))
        best, second = np.argsort(-scores)[:2]
        label = self.disease.labels[best]
        crop, condition = label.split("___")
        pct = round(float(scores[best]) * 100, 1)
        if crop != route[5:] or not accepted(scores[best], scores[second]):
            return {"status": "uncertain", "reason": "crop disagreement or low disease score",
                    "candidate": label, "confidence_pct": pct}
        status = "healthy" if condition.lower() == "healthy" else "pest" if "mite" in condition.lower() else "disease"
        return {"status": status, "part": "leaf",
                "label": label, "confidence_pct": pct}


def advisory(label, key):
    fields = ("root_cause", "visible_symptoms", "treatment", "prevention")
    prompt = (f"The provisional leaf classification is {label}. Give a farmer a JSON object with "
              f"four nonempty text fields: {', '.join(fields)}. Identify the likely cause category, "
              "describe signs to check, and give practical management steps. For healthy leaves provide maintenance only. Exclude chemicals and dosages. "
              "Recommend local confirmation before treatment. Do not claim to have examined the photo.")
    payload = {"model": os.getenv("GROQ_MODEL", "openai/gpt-oss-120b"),
               "messages": [{"role": "user", "content": prompt}],
               "response_format": {"type": "json_object"}}
    request = Request("https://api.groq.com/openai/v1/chat/completions",
                      data=json.dumps(payload).encode(),
                      headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json",
                               "User-Agent": "FarmEasy/1"})
    with urlopen(request, timeout=20) as response:
        result = json.loads(json.load(response)["choices"][0]["message"]["content"])
    if not isinstance(result, dict) or not all(isinstance(result.get(k), str) and result[k].strip() for k in fields):
        raise ValueError("Incomplete advisory")
    return {key: result[key] for key in fields}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("photo", type=Path)
    parser.add_argument("--assets", type=Path, default=ASSETS)
    args = parser.parse_args()
    result = Pipeline(args.assets).predict(args.photo)
    if result["status"] != "uncertain":
        key = os.getenv("GROQ_API_KEY")
        if key:
            try:
                result["advisory"] = advisory(result["label"], key)
            except (URLError, TimeoutError, ValueError, KeyError, IndexError, TypeError, OSError):
                print("AI guidance unavailable. The local prediction succeeded.", file=sys.stderr)
        else:
            print("Set GROQ_API_KEY to enable AI guidance.", file=sys.stderr)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
