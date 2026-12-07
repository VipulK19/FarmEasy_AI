"""Train the FarmEasy image router. See README for dataset sources and layout."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import random
import tarfile
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageOps
import pyarrow.parquet as pq
import tensorflow as tf

SIZE = 160
SEED = 412
SCORE = 0.65
MARGIN = 0.15
PRODUCE_NAMES = {
    "capsicum": "bell pepper",
    "sweetcorn": "corn",
    "jalepeno": "jalapeno",
    "raddish": "radish",
    "soy beans": "soybeans",
    "sweetpotato": "sweet potato",
}


def pixels(data):
    try:
        with Image.open(BytesIO(data)) as image:
            image.draft("RGB", (SIZE * 2, SIZE * 2))
            return np.asarray(ImageOps.exif_transpose(image).convert("RGB").resize(
                (SIZE, SIZE), Image.Resampling.BILINEAR))
    except (OSError, ValueError):
        return None


def read_examples(root, produce_archive, imagenette_archive):
    splits = {name: [] for name in ("train", "validation", "test")}
    rng = random.Random(SEED)
    for split in ("train", "test"):
        for path in sorted((root / "leaves" / split).glob("*/*")):
            splits[split].append(("leaf:" + path.parent.name, path))
    unknown = pq.read_table(root / "unknown.parquet", columns=["img"])["img"]
    unknown_indices = rng.sample(range(len(unknown)), 2300)
    for split, start, count in (("train", 0, 1300), ("validation", 1300, 400), ("test", 1700, 600)):
        indices = unknown_indices[start:start + count]
        splits[split].extend(("unknown", index) for index in indices)

    # Native-resolution negatives keep the router from relying on CIFAR's 32 px resolution.
    groups = {}
    with tarfile.open(imagenette_archive) as archive:
        for item in archive:
            parts = Path(item.name).parts
            if len(parts) == 4 and parts[1] in ("train", "val") and item.isfile():
                group = groups.setdefault((parts[1], parts[2]), [])
                limit = 70 if parts[1] == "train" else 30
                if len(group) < limit:
                    group.append(archive.extractfile(item).read())
    for (source_split, _), images in sorted(groups.items()):
        if source_split == "train":
            splits["train"].extend(("unknown", item) for item in images)
        else:
            splits["validation"].extend(("unknown", item) for item in images[:10])
            splits["test"].extend(("unknown", item) for item in images[10:])

    seen = set()
    arrays = {}
    with ZipFile(produce_archive) as archive:
        for name in sorted(archive.namelist()):
            parts = Path(name).parts
            if len(parts) >= 3 and parts[-3] in splits and Path(name).suffix.lower() in (".jpg", ".jpeg", ".png", ".webp"):
                raw_label = parts[-2].lower()
                splits[parts[-3]].append(("produce:" + PRODUCE_NAMES.get(raw_label, raw_label), name))

        with ThreadPoolExecutor(max_workers=8) as pool:
            def decode(source):
                if isinstance(source, int):
                    return pixels(unknown[source].as_py()["bytes"])
                if isinstance(source, bytes):
                    return pixels(source)
                return pixels(source.read_bytes() if isinstance(source, Path) else archive.read(source))

            # Reserve identical decoded images for the earliest split containing them.
            for split, examples in splits.items():
                images, labels = [], []
                for start in range(0, len(examples), 32):
                    batch = examples[start:start + 32]
                    decoded = pool.map(decode, (source for _, source in batch))
                    for (label, _), image in zip(batch, decoded):
                        if image is None:
                            continue
                        fingerprint = sha256(image.tobytes()).digest()
                        if fingerprint in seen:
                            continue
                        seen.add(fingerprint)
                        images.append(image)
                        labels.append(label)
                arrays[split] = np.stack(images), labels
                print(split, len(labels), dict(sorted(Counter(labels).items())), flush=True)
    return arrays


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("data", type=Path)
    parser.add_argument("weights", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--produce-archive", type=Path)
    args = parser.parse_args()
    tf.keras.utils.set_random_seed(SEED)
    tf.config.threading.set_intra_op_parallelism_threads(4)
    tf.config.threading.set_inter_op_parallelism_threads(2)

    splits = read_examples(args.data, args.produce_archive or args.data / "produce.zip",
                           args.data / "imagenette2-160.tgz")
    labels = sorted(set(splits["train"][1]))
    assert len([label for label in labels if label.startswith("produce:")]) == 34
    assert len([label for label in labels if label.startswith("leaf:")]) == 14
    backbone = tf.keras.applications.MobileNetV2(
        input_shape=(SIZE, SIZE, 3), alpha=.75, include_top=False, weights=str(args.weights), pooling="avg")
    backbone.trainable = False
    augment = tf.keras.Sequential([
        tf.keras.layers.RandomFlip("horizontal"),
        tf.keras.layers.RandomRotation(.11, fill_mode="reflect"),
        tf.keras.layers.RandomZoom(.12, fill_mode="reflect"),
        tf.keras.layers.RandomBrightness(.17, value_range=(0, 255)),
        tf.keras.layers.RandomContrast(.2),
    ])

    @tf.function
    def embed(images, training=False):
        images = tf.cast(images, tf.float32)
        if training:
            images = augment(images, training=True)
        return backbone(images / 127.5 - 1, training=False)

    def features(images, training=False):
        return np.concatenate([embed(images[i:i+48], training).numpy() for i in range(0, len(images), 48)])

    train, names = splits["train"]
    train_indices = np.asarray([labels.index(label) for label in names])
    weights = np.sqrt(len(names) / (len(labels) * np.bincount(train_indices)))
    train_features = np.concatenate([features(train), features(train, True), features(train, True)])
    train_indices = np.tile(train_indices, 3)
    head = tf.keras.Sequential([
        tf.keras.layers.Input((train_features.shape[-1],)),
        tf.keras.layers.Dropout(.2),
        tf.keras.layers.Dense(len(labels), activation="softmax", kernel_regularizer=tf.keras.regularizers.l2(.0001)),
    ])
    head.compile(optimizer=tf.keras.optimizers.Adam(.002), loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    head.fit(train_features, train_indices, sample_weight=weights[train_indices], batch_size=96, epochs=22, verbose=2)

    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2

    @tf.function(input_signature=[tf.TensorSpec((1, SIZE, SIZE, 3), tf.float32)])
    def predict(rgb):
        return head(embed(rgb), training=False)

    frozen = convert_variables_to_constants_v2(predict.get_concrete_function())
    converter = tf.lite.TFLiteConverter.from_concrete_functions([frozen])
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_types = [tf.float16]
    args.output.mkdir(parents=True, exist_ok=True)
    model = converter.convert()
    (args.output / "crop_image_router.tflite").write_bytes(model)
    (args.output / "crop_image_router_labels.txt").write_text("\n".join(labels) + "\n", encoding="utf-8")
    evaluate(model, labels, splits)


def evaluate(model, labels, splits):
    interpreter = tf.lite.Interpreter(model_content=model, num_threads=2)
    interpreter.allocate_tensors()
    input_index = interpreter.get_input_details()[0]["index"]
    output_index = interpreter.get_output_details()[0]["index"]
    for split in ("validation", "test"):
        images, expected = splits[split]
        guesses = []
        for image in images:
            interpreter.set_tensor(input_index, image[None].astype(np.float32))
            interpreter.invoke()
            scores = interpreter.get_tensor(output_index)[0]
            second, best = np.argsort(scores)[-2:]
            accepted = scores[best] >= SCORE and scores[best] - scores[second] >= MARGIN
            guesses.append(labels[best] if accepted else "unknown")
        for group in ("leaf", "produce", "unknown"):
            rows = [(a, b) for a, b in zip(expected, guesses) if a.split(":")[0] == group]
            if rows:
                print(split, group, "correct", sum(a == b for a, b in rows),
                      "rejected", sum(b == "unknown" for a, b in rows),
                      "total", len(rows), flush=True)


if __name__ == "__main__":
    main()
