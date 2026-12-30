// Single-board CPU evaluator for Zhizi b24 (KataGomo v102).
// The NeuralNet interface and output conventions come from KataGomo, see LICENSE-KataGomo.
#include "neuralnet/nninterface.h"
#include "neuralnet/desc.h"
#include "neuralnet/nneval.h"
#include "neuralnet/nninputs.h"
#include "attention_op.h"
#include "cluster.h"
#include <algorithm>
#include <array>
#include <cstdlib>
#ifdef _WIN32
#include <filesystem>
#endif
#include <iostream>
#include <memory>

using namespace std;

namespace {
constexpr int Size = 15;
constexpr int Points = Size * Size;
constexpr int Spatial = 22;
constexpr int GlobalCount = 39;
constexpr const char* Inputs[] = {"input_spatial", "input_global"};
// The ownership head isn't used for Gomoku, so skip its output allocation.
constexpr const char* Outputs[] = {"out_policy", "out_value", "out_miscvalue", "out_moremiscvalue"};

template<size_t N>
Ort::Value tensor(Ort::MemoryInfo& memory, array<float, N>& buffer, initializer_list<int64_t> shape) {
  return Ort::Value::CreateTensor<float>(memory, buffer.data(), buffer.size(), shape.begin(), shape.size());
}
}

void NeuralNet::globalInitialize() {}
void NeuralNet::globalCleanup() {}

struct LoadedModel {
  ModelDesc desc;
  string file;
  explicit LoadedModel(const string& path): file(path) {
    ModelDesc::loadFromONNX(path, desc);
    if(desc.version != 102 || desc.name != "b24c256h8tflrs_mask-s6209143296-d4371059328" ||
       desc.numInputChannels != Spatial || desc.numInputGlobalChannels != GlobalCount ||
       desc.onnxHeader.pos_len_x != Size || desc.onnxHeader.pos_len_y != Size)
      throw StringError("Expected Zhizi b24 v102 on a 15x15 board");
  }
};

LoadedModel* NeuralNet::loadModelFile(const string& file, const string&) { return new LoadedModel(file); }
void NeuralNet::freeLoadedModel(LoadedModel* model) { delete model; }
string NeuralNet::getModelName(const LoadedModel* model) { return model->desc.name; }
int NeuralNet::getModelVersion(const LoadedModel* model) { return model->desc.version; }
const ModelDesc& NeuralNet::getModelDesc(const LoadedModel* model) { return model->desc; }
Rules NeuralNet::getSupportedRules(const LoadedModel* model, const Rules& rules, bool& supported) {
  return model->desc.getSupportedRules(rules, supported);
}

struct ComputeContext {};
ComputeContext* NeuralNet::createComputeContext(
  const vector<int>&, Logger*, int x, int y, const string&, const string&, bool, enabled_t, enabled_t nhwc,
  bool, const LoadedModel*) {
  if(x != Size || y != Size || nhwc == enabled_t::True) throw StringError("Expected NCHW 15x15");
  return new ComputeContext();
}
void NeuralNet::freeComputeContext(ComputeContext* context) { delete context; }

struct ComputeHandle {
  Ort::Env env{ORT_LOGGING_LEVEL_WARNING, "ZhiziB24"};
  zhizi::Extensions operators;
  Ort::Session session{nullptr};
  ComputeHandle(const string& file, int threads) {
    Ort::SessionOptions options;
    operators.attach(options);
    options.SetIntraOpNumThreads(threads);
    options.SetExecutionMode(ExecutionMode::ORT_SEQUENTIAL);
    options.SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_ENABLE_ALL);
    // Permit short worker spins only for explicit high-throughput searches.
    const char* spin = std::getenv("B24_SPIN");
    options.AddConfigEntry("session.intra_op.allow_spinning", spin && spin[0] == '1' ? "1" : "0");
#ifdef _WIN32
    session = Ort::Session(env, filesystem::u8path(file).c_str(), options);
#else
    session = Ort::Session(env, file.c_str(), options);
#endif
  }
};

ComputeHandle* NeuralNet::createComputeHandle(ComputeContext*, const LoadedModel* model, Logger*,
    int, bool, bool nhwc, int, int lane, int threads) {
  if(nhwc) throw StringError("Unexpected NHWC input");
  return new ComputeHandle(model->file, zhizi::place(threads, lane));
}
void NeuralNet::freeComputeHandle(ComputeHandle* handle) { delete handle; }
bool NeuralNet::isUsingFP16(const ComputeHandle*) { return false; }
void NeuralNet::printDevices() { cout << "Zhizi b24 CPU" << endl; }

// One owner per evaluation worker. Never resize the arrays after creating the tensor views.
struct InputBuffers {
  array<float, Spatial * Points> spatial{};
  array<float, GlobalCount> globals{};
  array<float, 4 * (Points + 1)> policy{};
  array<float, 3> value{};
  array<float, 10> misc{};
  array<float, 8> extra{};
  Ort::MemoryInfo memory{Ort::MemoryInfo::CreateCpu(OrtArenaAllocator, OrtMemTypeDefault)};
  Ort::Value inputs[2] = {
    tensor(memory, spatial, {1, Spatial, Size, Size}), tensor(memory, globals, {1, GlobalCount})
  };
  Ort::Value outputs[4] = {
    tensor(memory, policy, {1, 4, Points + 1}), tensor(memory, value, {1, 3}),
    tensor(memory, misc, {1, 10}), tensor(memory, extra, {1, 8})
  };
};

InputBuffers* NeuralNet::createInputBuffers(const LoadedModel*, int, int x, int y) {
  if(x != Size || y != Size) throw StringError("Expected 15x15 input buffers");
  return new InputBuffers();
}
void NeuralNet::freeInputBuffers(InputBuffers* buffers) { delete buffers; }

void NeuralNet::getOutput(ComputeHandle* handle, InputBuffers* b, int batch,
    NNResultBuf** positions, vector<NNOutput*>& results, float* policies) {
  if(batch != 1) throw StringError("Mobile inference requires a single position");
  const auto* input = positions[0];
  copy_n(input->rowGlobal, GlobalCount, b->globals.data());
  SymmetryHelpers::copyInputsWithSymmetry(input->rowSpatial, b->spatial.data(), 1, Size, Size,
                                         Spatial, false, input->symmetry);
  // Write into fixed-size buffers. ORT checks the element types and shapes on every run.
  handle->session.Run(Ort::RunOptions{nullptr}, Inputs, b->inputs, 2, Outputs, b->outputs, 4);
  SymmetryHelpers::copyOutputsWithSymmetry(b->policy.data(), policies, 1, Size, Size, input->symmetry);
  policies[Points] = b->policy[Points];
  auto* out = results[0];
  out->whiteWinProb = b->value[0];
  out->whiteLossProb = b->value[1];
  out->whiteNoResultProb = b->value[2];
  out->varTimeLeft = b->misc[3];
  out->shorttermWinlossError = b->extra[0];
}
