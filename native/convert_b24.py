"""Prepare the single-board Zhizi b24 v102 asset. No weights are downloaded."""
import argparse
import hashlib
import tempfile
from pathlib import Path
import onnx
from onnx import helper
from onnxruntime.quantization import QuantType, quantize_dynamic

SOURCE_SHA = "92ec1e7cf101e41c128ec8b0093f6eec893ee5fa757730edeb619e5334c8147c"
MOBILE_SHA = "0654cddd8361315d524fd6e706cd0e7014ed4e2c22587d645229464afdcb45e0"


def specialize(model):
    graph = model.graph
    # The engine only accepts one complete, unpadded 15x15 board.
    for value in list(graph.input) + list(graph.output):
        value.type.tensor_type.shape.dim[0].dim_value = 1
    nodes = list(graph.node)
    initializers = {tensor.name: tensor for tensor in graph.initializer}
    producers = {output: node for node in nodes for output in node.output}
    replacements = {}
    for index in range(24):
        prefix = f"/model/blocks.{index}/"

        def value(suffix):
            return prefix + suffix + "_output_0"

        # The next block immediately undoes the previous NCHW conversion.
        if index:
            replacements[value("Transpose")] = f"/model/blocks.{index-1}/Add_5_output_0"
        split = producers[producers[value("Reshape_4")].input[0]]
        if split.op_type != "Split" or len(split.output) != 3:
            raise ValueError("Unexpected b24 projection layout")
        # Input plane 0 is all ones for a full board. The padding mask is identically zero.
        output = prefix + "attn"
        nodes.append(helper.make_node(
            "Attention15", [split.input[0], value("Unsqueeze_16"), value("Unsqueeze_17")],
            [output], name=output.replace("/", "_"), domain="zhizi"))
        replacements[value("Reshape_9")] = output

    for node in nodes:
        for i, source in enumerate(node.input):
            if source in replacements:
                node.input[i] = replacements[source]
    # Deterministic traversal from the declared outputs trims replaced layers and
    # unused initializers. Keep the original model metadata for KataGomo.
    edges = {name: i for i, node in enumerate(nodes) for name in node.output}
    seen, needed, order = set(), set(), []

    def visit(key):
        if key in initializers:
            needed.add(key)
        elif key in edges:
            i = edges[key]
            if i not in seen:
                seen.add(i)
                for source in nodes[i].input:
                    visit(source)
                order.append(nodes[i])
        elif key not in ("input_spatial", "input_global", ""):
            raise ValueError("Unresolved input " + key)

    for item in graph.output:
        visit(item.name)
    del graph.node[:]
    del graph.initializer[:]
    del graph.value_info[:]
    graph.node.extend(order)
    graph.initializer.extend([v for k, v in initializers.items() if k in needed])
    model.opset_import.append(helper.make_opsetid("com.microsoft", 1))
    model.opset_import.append(helper.make_opsetid("zhizi", 1))
    if sum(n.op_type == "Attention15" for n in order) != 24:
        raise ValueError("Unexpected b24 block count")
    onnx.checker.check_model(model)


def convert(source, destination):
    if hashlib.sha256(source.read_bytes()).hexdigest() != SOURCE_SHA:
        raise ValueError("The source must be the original b24 release asset")
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "quantized.onnx"
        quantize_dynamic(str(source), str(path), op_types_to_quantize=["MatMul"],
                         weight_type=QuantType.QUInt8, per_channel=True,
                         reduce_range=False, extra_options={"MatMulConstBOnly": True})
        model = onnx.load(path)
        specialize(model)
        data = model.SerializeToString()
        digest = hashlib.sha256(data).hexdigest()
        print(len(data), digest)
        if digest != MOBILE_SHA:
            raise ValueError("Different generated asset. Check the pinned tool versions.")
        # An accidental source == destination must never replace the original FP32 asset.
        with destination.open("xb") as file:
            file.write(data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.output.exists():
        parser.error("Select a new output file. Existing weights are never replaced.")
    convert(args.source, args.output)
