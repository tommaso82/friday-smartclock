"""Generate fixed MEL shapes, prove equivalence before writing the asset."""
import hashlib
import json
from pathlib import Path
import numpy as np
import flatbuffers
import tensorflow as tf
from tensorflow.lite.python import schema_py_generated as schema

root = Path("app/src/main/assets/openwakeword")
path = root / "melspectrogram.tflite"
upstream = path.read_bytes()
original_sha = "96fa0adccb6e8cf95cb14465409a1a2898ee4a96a85bb9ed3c7eb0e68bf163e8"
assert hashlib.sha256(upstream).hexdigest() == original_sha
rng = np.random.default_rng(814)
samples = [
    rng.uniform(-32768, 32767, (1, 1760)).astype(np.float32),
    (32767 * np.sin(2 * np.pi * 440 * np.arange(1760) / 16000)).astype(np.float32)[None, :],
    np.zeros((1, 1760), np.float32),
]
def interpreter(data, reference=False):
    kwargs = {"model_content": data, "num_threads": 1}
    if reference:
        kwargs["experimental_preserve_all_tensors"] = True
        kwargs["experimental_op_resolver_type"] = tf.lite.experimental.OpResolverType.BUILTIN_WITHOUT_DEFAULT_DELEGATES
    return tf.lite.Interpreter(**kwargs)

def invoke(it, x):
    inp = it.get_input_details()[0]
    it.set_tensor(inp["index"], x)
    it.invoke()
    return it.get_tensor(it.get_output_details()[0]["index"]).copy()

shape_probe = interpreter(upstream, True)
shape_probe.resize_tensor_input(0, [1, 1760])
shape_probe.allocate_tensors()
assert invoke(shape_probe, samples[0]).shape == (1, 1, 8, 32)
model = schema.ModelT.InitFromObj(schema.Model.GetRootAsModel(upstream, 0))
assert len(model.subgraphs) == 1
sub = model.subgraphs[0]
assert list(sub.inputs) == [0] and list(sub.outputs) == [40]
for i, tensor in enumerate(sub.tensors):
    shape = shape_probe._get_tensor_details(i, 0)["shape"].astype(np.int32)
    assert np.all(shape > 0), (i, shape)
    tensor.shape = shape
    tensor.shapeSignature = shape.copy()
    print("tensor", i, shape.tolist(), flush=True)
builder = flatbuffers.Builder(len(upstream) + 16384)
builder.Finish(model.Pack(builder), file_identifier=b"TFL3")
static = bytes(builder.Output())
parsed = schema.Model.GetRootAsModel(static, 0)
sg = parsed.Subgraphs(0)
for i in range(sg.TensorsLength()):
    t = sg.Tensors(i)
    assert all(t.Shape(j) > 0 for j in range(t.ShapeLength())), i
    assert all(t.ShapeSignature(j) > 0 for j in range(t.ShapeSignatureLength())), i
assert list(sg.Tensors(0).ShapeAsNumpy()) == [1, 1760]
assert list(sg.Tensors(40).ShapeAsNumpy()) == [1, 1, 8, 32]

max_error = 0.0
for reference in (False, True):
    ref = interpreter(upstream, reference)
    ref.resize_tensor_input(0, [1, 1760])
    ref.allocate_tensors()
    fixed = interpreter(static, reference)
    fixed.allocate_tensors()
    for x in samples:
        a, b = invoke(ref, x), invoke(fixed, x)
        assert a.shape == b.shape == (1, 1, 8, 32)
        assert np.isfinite(a).all() and np.isfinite(b).all()
        delta = float(np.max(np.abs(a - b)))
        print("EQUIVALENCE reference_no_delegate=", reference, "max_abs=", delta, flush=True)
        assert delta < 1e-6, delta
        max_error = max(max_error, delta)

expected = {
    "melspectrogram.tflite": ([1, 1760], 256),
    "embedding_model.tflite": ([1, 76, 32, 1], 96),
    "hey_friday.tflite": ([1, 16, 96], 1),
    "hey_jarvis_v0.1.tflite": ([1, 16, 96], 1),
}
for name, (shape, size) in expected.items():
    it = interpreter(static if name == path.name else (root / name).read_bytes())
    it.allocate_tensors()
    inp = it.get_input_details()[0]
    assert inp["shape"].tolist() == shape and inp["dtype"] == np.float32, name
    out = invoke(it, np.zeros(shape, np.float32))
    assert out.size == size and out.dtype == np.float32 and np.isfinite(out).all(), name
    print("NO RESIZE SMOKE OK", name, out.shape, flush=True)

digest = hashlib.sha256(static).hexdigest()
blob = hashlib.sha1(b"blob " + str(len(static)).encode() + b"\0" + static).hexdigest()
manifest_path = root / "provenance.json"
manifest = json.loads(manifest_path.read_text())
manifest["notice"] = manifest["notice"].replace("All binary files unmodified.", "Only MEL tensor shape metadata changed; other binary files unmodified.")
entry = next(m for m in manifest["models"] if m["name"] == path.name)
entry.update(size=len(static), sha256=digest, git_blob=blob,
             upstream_sha256=original_sha, upstream_size=len(upstream),
             modification="Static tensor shapes for input [1, 1760], output [1, 1, 8, 32]; original operators and weights retained.",
             verification={"tensorflow": tf.__version__, "max_abs_error": max_error,
                           "inputs": ["seeded uniform PCM", "440 Hz sine", "zero"],
                           "delegate_modes": ["default", "none"]})
notice_path = root / "NOTICE-models.txt"
notice = notice_path.read_text().replace("Models unchanged.", "MEL tensor shape metadata fixed for input [1, 1760] and output [1, 1, 8, 32]; weights and operators unchanged. Other models unchanged.")
notice += f"Static MEL size: {len(static)} bytes; SHA256: {digest}\nUpstream MEL SHA256: {original_sha}\n"
# Write only after every numerical and smoke assertion passed.
path.write_bytes(static)
manifest_path.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n")
notice_path.write_text(notice)
print("VERIFIED STATIC", len(static), digest, blob, "max_abs_error", max_error, flush=True)
