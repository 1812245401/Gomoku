#pragma once
// Attention for the 24 fixed-size transformer blocks of KataGomo b24 v102.
// Q, K and V are adjacent channel groups of the projection. Every board point
// is in bounds. Rotation data is specific to both the token and the head.
#ifdef __aarch64__
#include <arm_neon.h>
#endif
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
namespace zhizi {
constexpr int n = 225, d = 32, h = 8, width = d * h, qkv = width * 3,
              stride = 240;
constexpr float factor = .4204482f;  // d^(-1/4) on both Q and K
struct Frame {
  const float *p, *cos, *sin;
  float* output;
};

#if !defined(__aarch64__) || defined(ZHIZI_VALIDATE)
// Independent scalar implementation, used for desktop regression and device
// equivalence tests.
inline void reference(void* context, size_t headIndex) {
  const Frame& f = *static_cast<const Frame*>(context);
  float Q[n][d], K[n][d];
  for (int t = 0; t < n; ++t) {
    const int offset = t * width + int(headIndex) * d;
    for (int j = 0; j < d; j += 2) {
      const float c = f.cos[(offset + j) / 2], s = f.sin[(offset + j) / 2];
      const float* q = f.p + t * qkv + headIndex * d + j;
      const float* k = q + width;
      Q[t][j] = (q[0] * c - q[1] * s) * factor;
      Q[t][j + 1] = (q[0] * s + q[1] * c) * factor;
      K[t][j] = (k[0] * c - k[1] * s) * factor;
      K[t][j + 1] = (k[0] * s + k[1] * c) * factor;
    }
  }
  for (int r = 0; r < n; r++) {
    float weights[n];
    for (int c = 0; c < n; c++) {
      float dot = 0;
      for (int j = 0; j < d; j++) dot += Q[r][j] * K[c][j];
      weights[c] = dot;
    }
    const float hi = *std::max_element(weights, weights + n);
    float sum = 0;
    for (float& w : weights) {
      w = std::exp(w - hi);
      sum += w;
    }
    float* out = f.output + r * width + headIndex * d;
    std::fill_n(out, d, 0.f);
    for (int c = 0; c < n; c++) {
      float w = weights[c] / sum;
      const float* v = f.p + c * qkv + 2 * width + headIndex * d;
      for (int j = 0; j < d; j++) out[j] += w * v[j];
    }
  }
}
#endif

#ifdef __aarch64__
using V = float32x4_t;
// Shifted softmax only needs exp(x) for x <= 0. Reduce to +/- ln(2)/2.
inline V expNeg(V x) {
  x = vmaxq_f32(x, vdupq_n_f32(-80));
  V p = vrndnq_f32(vmulq_n_f32(x, 1.4426950408889634f));
  V r = vfmsq_n_f32(x, p, 0.693145751953125f);
  r = vfmsq_n_f32(r, p, 1.428606765330187e-6f);
  V v = vdupq_n_f32(1.0f / 720);
  v = vfmaq_f32(vdupq_n_f32(1.0f / 120), v, r);
  v = vfmaq_f32(vdupq_n_f32(1.0f / 24), v, r);
  v = vfmaq_f32(vdupq_n_f32(1.0f / 6), v, r);
  v = vfmaq_f32(vdupq_n_f32(.5f), v, r);
  v = vfmaq_f32(vdupq_n_f32(1), v, r);
  v = vfmaq_f32(vdupq_n_f32(1), v, r);
  int32x4_t e = vshlq_n_s32(vaddq_s32(vcvtq_s32_f32(p), vdupq_n_s32(127)), 23);
  return vmulq_f32(v, vreinterpretq_f32_s32(e));
}
inline void softmax(float* x) {
  V m = vdupq_n_f32(x[224]);
  // Four independent maximum reductions and multiple independent exp
  // polynomials hide SIMD latency. Accumulate in the original order so the
  // last bits of the result are unchanged. The final block includes padding.
  V m1 = m, m2 = m, m3 = m;
  for (int i = 0; i < 224; i += 16) {
    m = vmaxq_f32(m, vld1q_f32(x + i));
    m1 = vmaxq_f32(m1, vld1q_f32(x + i + 4));
    m2 = vmaxq_f32(m2, vld1q_f32(x + i + 8));
    m3 = vmaxq_f32(m3, vld1q_f32(x + i + 12));
  }
  m = vdupq_n_f32(vmaxvq_f32(vmaxq_f32(vmaxq_f32(m, m1), vmaxq_f32(m2, m3))));
  V sum = vdupq_n_f32(0);
  x[225] = x[226] = x[227] = -1e30f;
  constexpr int block = 8, end = 228 / (4 * block) * (4 * block);
  for (int i = 0; i < end; i += 4 * block) {
    V values[block];
#pragma unroll
    for (int j = 0; j < block; ++j)
      values[j] = expNeg(vsubq_f32(vld1q_f32(x + i + 4 * j), m));
#pragma unroll
    for (int j = 0; j < block; ++j) {
      sum = vaddq_f32(sum, values[j]);
      vst1q_f32(x + i + 4 * j, values[j]);
    }
  }
  for (int i = end; i < 228; i += 4) {
    V value = expNeg(vsubq_f32(vld1q_f32(x + i), m));
    sum = vaddq_f32(sum, value);
    vst1q_f32(x + i, value);
  }
  V scale = vdupq_n_f32(1.f / vaddvq_f32(sum));
  for (int i = 0; i < 228; i += 4)
    vst1q_f32(x + i, vmulq_f32(vld1q_f32(x + i), scale));
}
// 225 queries form 45 complete tiles of five rows. Four vectors cover
// 16 columns. The last key uses one vector, with three padded lanes.
template <int sa, int sb, int sc, int inner, int cols, int lanes = 4>
inline void matTile(const float* __restrict a, const float* __restrict b,
                    float* __restrict y) {
  for (int j = 0; j < cols; j += 4 * lanes) {
    V c[5][lanes] = {};
#pragma clang loop unroll(disable)
    for (int k = 0; k < inner; k += 4) {
      V x[5];
#pragma unroll
      for (int r = 0; r < 5; r++) x[r] = vld1q_f32(a + r * sa + k);
#define STEP(i)                                              \
  {                                                        \
    V w[lanes];                                              \
    for (int z = 0; z < lanes; z++)                          \
      w[z] = vld1q_f32(b + (k + i) * sb + j + 4 * z);        \
    for (int r = 0; r < 5; r++)                              \
      for (int z = 0; z < lanes; z++)                        \
        c[r][z] = vfmaq_laneq_f32(c[r][z], w[z], x[r], i);   \
  }
      STEP(0)
      STEP(1)
      STEP(2)
      STEP(3)
#undef STEP
    }
    for (int r = 0; r < 5; r++)
      for (int z = 0; z < lanes; z++) vst1q_f32(y + r * sc + j + z * 4, c[r][z]);
  }
}

inline void rotate(float* __restrict dest, const float* __restrict src, V c,
                   V s) {
  auto q = vld2q_f32(src);
  V real = vsubq_f32(vmulq_f32(q.val[0], c), vmulq_f32(q.val[1], s));
  V imag = vaddq_f32(vmulq_f32(q.val[0], s), vmulq_f32(q.val[1], c));
  float32x4x2_t v = {{vmulq_n_f32(real, factor), vmulq_n_f32(imag, factor)}};
  vst2q_f32(dest, v);
}
inline void transpose(float* dst, const float* x) {
  V a = vld1q_f32(x), b = vld1q_f32(x + d), c = vld1q_f32(x + d * 2),
    e = vld1q_f32(x + d * 3);
  auto u = vtrnq_f32(a, b), v = vtrnq_f32(c, e);
  for (int j = 0; j < 2; j++) {
    vst1q_f32(dst + j * stride,
              vcombine_f32(vget_low_f32(u.val[j]), vget_low_f32(v.val[j])));
    vst1q_f32(dst + (j + 2) * stride,
              vcombine_f32(vget_high_f32(u.val[j]), vget_high_f32(v.val[j])));
  }
}
// Reuse each rotated Q, transposed K and packed V across the entire head.
// Only five score rows are live at once. Preserve the FP32 accumulation order.
inline void head(void* ctx, size_t i) {
  const Frame& f = *static_cast<const Frame*>(ctx);
  alignas(64) float Q[n * d], K[d * stride], Y[228 * d];
  alignas(64) float slice[4 * d], weights[5 * stride];
  // Prime all padding without clearing locations that will be overwritten.
  memset(Y + n * d, 0, 3 * d * sizeof(float));
  for (int k = 0; k < d; k++)
    memset(K + k * stride + n, 0, (stride - n) * sizeof(float));
  for (int base = 0; base < n; base += 4) {
    if (base == 224) memset(slice + d, 0, 3 * d * sizeof(float));
    for (int a = 0; a < std::min(4, n - base); a++) {
      int row = base + a;
      const float* src = f.p + row * qkv + i * d;
      const size_t rc = (row * width + i * d) / 2;
      for (int j = 0; j < d; j += 8) {
        V c = vld1q_f32(f.cos + rc + j / 2), s = vld1q_f32(f.sin + rc + j / 2);
        rotate(Q + row * d + j, src + j, c, s);
        rotate(slice + a * d + j, src + width + j, c, s);
      }
      memcpy(Y + row * d, src + 2 * width, d * sizeof(float));
    }
    for (int j = 0; j < d; j += 4) transpose(K + j * stride + base, slice + j);
  }
  static_assert(n == 225 && d == 32, "Expected 15x15 b24 attention");
  for (int r = 0; r < n; r += 5) {
    matTile<d, stride, stride, d, 224>(Q + r * d, K, weights);
    matTile<d, stride, stride, d, 4, 1>(Q + r * d, K + 224, weights + 224);
    for (int row = 0; row < 5; row++) softmax(weights + row * stride);
    matTile<stride, d, width, 228, d>(weights, Y, f.output + r * width + i * d);
  }
}

#else
inline void head(void* context, size_t index) { reference(context, index); }
#endif
}  // namespace zhizi
