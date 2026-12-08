"""Train and evaluate a MobileNetV2 disease classifier compatible with the Android app."""
import argparse
from pathlib import Path

import numpy as np
import tensorflow as tf

from predict_disease import ASSETS, Model, load_rgb

SIZE = 128
SEED = 412
BATCH = 32


def dataset(root, labels, training=False):
    folders = {item.name for item in root.iterdir() if item.is_dir()}
    if folders != set(labels):
        raise ValueError(f"{root}: missing {set(labels)-folders}, unexpected {folders-set(labels)}")
    paths, targets = [], []
    for index, label in enumerate(labels):
        files = sorted(p for p in (root / label).iterdir() if p.suffix.lower() in {".png", ".jpeg", ".jpg"})
        if not files:
            raise ValueError(f"No images in {root / label}")
        paths.extend(str(f) for f in files)
        targets.extend([index] * len(files))
    ds = tf.data.Dataset.from_tensor_slices((paths, targets))
    if training:
        ds = ds.shuffle(len(paths), seed=SEED)

    def decode(path, target):
        rgb = tf.numpy_function(lambda p: load_rgb(np.asarray(p).item().decode(), SIZE), [path], tf.float32)
        rgb.set_shape((SIZE, SIZE, 3))
        return rgb, target

    return ds.map(decode, num_parallel_calls=4).batch(BATCH).prefetch(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path, help="train, validation and test subdirectories")
    parser.add_argument("output", type=Path, help="new directory for candidate Android assets")
    parser.add_argument("--weights", default="imagenet", help="ImageNet weights or a local alpha=0.75 weights file")
    parser.add_argument("--epochs", type=int, default=20)
    parser.add_argument("--fine-tune-epochs", type=int, default=8)
    args = parser.parse_args()
    if args.output.exists():
        parser.error("Choose a new directory for the candidate export")
    if args.epochs < 1 or args.fine_tune_epochs < 0:
        parser.error("Training requires at least one head epoch and nonnegative fine-tuning epochs")
    tf.keras.utils.set_random_seed(SEED)
    labels = (ASSETS / "crop_disease_labels.txt").read_text().splitlines()
    train, val, test = [dataset(args.data / name, labels, name == "train")
                        for name in ("train", "validation", "test")]
    backbone = tf.keras.applications.MobileNetV2(input_shape=(SIZE, SIZE, 3), alpha=.75,
                                                  include_top=False, pooling="avg", weights=args.weights)
    backbone.trainable = False
    rgb = tf.keras.Input((SIZE, SIZE, 3))
    augment = tf.keras.Sequential([tf.keras.layers.RandomFlip("horizontal"),
                                   tf.keras.layers.RandomRotation(.08, fill_mode="reflect"),
                                   tf.keras.layers.RandomContrast(.12)])
    normalize = tf.keras.layers.Rescaling(1 / 127.5, offset=-1)
    dropout = tf.keras.layers.Dropout(.25)
    head = tf.keras.layers.Dense(len(labels), activation="softmax")
    model = tf.keras.Model(rgb, head(dropout(backbone(normalize(augment(rgb)), training=False))))

    def fit(rate, epochs):
        model.compile(tf.keras.optimizers.Adam(rate), loss="sparse_categorical_crossentropy",
                      metrics=["accuracy"])
        model.fit(train, validation_data=val, epochs=epochs, verbose=2, callbacks=[
            tf.keras.callbacks.EarlyStopping(monitor="val_loss", patience=4, restore_best_weights=True)])

    fit(.001, args.epochs)
    if args.fine_tune_epochs:
        head_weights = model.get_weights()
        head_loss = model.evaluate(val, verbose=0)[0]
        backbone.trainable = True
        for layer in backbone.layers[:-25]:
            layer.trainable = False
        fit(.00003, args.fine_tune_epochs)
        if model.evaluate(val, verbose=0)[0] > head_loss:
            model.set_weights(head_weights)

    # Export only inference operations. The caller always supplies raw float32 RGB.
    inference = tf.keras.Model(rgb, head(backbone(normalize(rgb), training=False)))
    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2

    @tf.function(input_signature=[tf.TensorSpec([1, SIZE, SIZE, 3], tf.float32)])
    def infer(pixels):
        return inference(pixels, training=False)

    frozen = convert_variables_to_constants_v2(infer.get_concrete_function())
    export = tf.lite.TFLiteConverter.from_concrete_functions([frozen]).convert()
    args.output.mkdir(parents=True)
    (args.output / "crop_disease_model.tflite").write_bytes(export)
    (args.output / "crop_disease_labels.txt").write_text("\n".join(labels) + "\n", encoding="utf-8")
    lite = Model(args.output, "crop_disease_model.tflite", "crop_disease_labels.txt")
    baseline = Model(ASSETS, "crop_disease_model.tflite", "crop_disease_labels.txt")
    correct = previous = total = 0
    for images, targets in test:
        for image, expected in zip(images.numpy(), targets.numpy()):
            correct += int(np.argmax(lite.scores(image)) == expected)
            previous += int(np.argmax(baseline.scores(image)) == expected)
            total += 1
    print(f"Held-out disease-only top-1: candidate {correct}/{total}, packaged {previous}/{total}")


if __name__ == "__main__":
    main()
