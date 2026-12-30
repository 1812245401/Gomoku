#pragma once
#include <onnxruntime_cxx_api.h>

#include <new>

#include "attention.h"
namespace zhizi {
struct AttentionKernel {
  OrtStatusPtr ComputeV2(OrtKernelContext* raw) noexcept {
    try {
      Ort::KernelContext c(raw);
      auto projected = c.GetInput(0), cos = c.GetInput(1), sin = c.GetInput(2);
      if (projected.GetTensorTypeAndShapeInfo().GetElementCount() != n * qkv ||
          cos.GetTensorTypeAndShapeInfo().GetElementCount() != n * width / 2 ||
          sin.GetTensorTypeAndShapeInfo().GetElementCount() != n * width / 2)
        return Ort::GetApi().CreateStatus(
            ORT_INVALID_ARGUMENT,
            "Expected one 225 x 768 projection and two 225 x 128 rotations");
      const int64_t dims[] = {1, n, width};
      Frame f{projected.GetTensorData<float>(), cos.GetTensorData<float>(),
              sin.GetTensorData<float>(),
              c.GetOutput(0, dims, 3).GetTensorMutableData<float>()};
      c.ParallelFor(head, h, h, &f);
      return nullptr;
    } catch (const std::exception& e) {
      return Ort::GetApi().CreateStatus(ORT_RUNTIME_EXCEPTION, e.what());
    }
  }
};

struct AttentionOp : Ort::CustomOpBase<AttentionOp, AttentionKernel, true> {
  OrtStatusPtr CreateKernelV2(const OrtApi& api, const OrtKernelInfo*,
                              void** ptr) const noexcept {
    *ptr = new (std::nothrow) AttentionKernel;
    return *ptr ? nullptr
                : api.CreateStatus(ORT_FAIL, "Unable to initialize attention");
  }
  const char* GetName() const { return "Attention15"; }
  size_t GetInputTypeCount() const { return 3; }
  ONNXTensorElementDataType GetInputType(size_t) const {
    return ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT;
  }
  size_t GetOutputTypeCount() const { return 1; }
  ONNXTensorElementDataType GetOutputType(size_t) const {
    return ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT;
  }
};

// ORT retains the domain and op pointers for the entire session lifetime.
struct Extensions {
  AttentionOp op;
  Ort::CustomOpDomain domain{"zhizi"};
  void attach(Ort::SessionOptions& options) {
    domain.Add(&op);
    options.Add(domain);
  }
};
}  // namespace zhizi
