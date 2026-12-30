// Run on the target device. Deliberately use identical data for both paths.
#define ZHIZI_VALIDATE
#include "attention.h"
#include <cstdio>
#include <random>
#include <vector>

int main() {
  using namespace zhizi;
  std::mt19937 gen(73);
  std::uniform_real_distribution<float> random(-1, 1);
  std::vector<float> projection(n * qkv), angles(n * width/2), sine(angles.size());
  std::vector<float> truth(n * width), out(truth.size());
  for (float scale: {0.f, .1f, 1.f, 2.f, 3.5f}) {
    for (int r = 0; r < n; r++) {
      for (int j = 0; j < qkv; j++)
        projection[r * qkv+j] = random(gen) * (j < 2 * width ? scale : 1.f);
    }
    for (size_t j = 0; j < angles.size(); j++) {
      float x = random(gen) * 32.f;
      angles[j] = std::cos(x);
      sine[j] = std::sin(x);
    }
    Frame fast{projection.data(), angles.data(), sine.data(), out.data()};
    Frame slow{projection.data(), angles.data(), sine.data(), truth.data()};
    for (int i=0; i<h; ++i) {
      reference(&slow, i);
      head(&fast, i);
    }
    double error = 0, maximum = 0;
    for (size_t i = 0; i < truth.size(); i++) {
      if (!std::isfinite(out[i])) return 2;
      double diff = std::abs(truth[i] - out[i]);
      error += diff;
      maximum = std::max(maximum, diff);
    }
    std::printf("q/k scale %.2f: %zu values, mean %.3g, peak %.3g\n",
                scale, out.size(), error / out.size(), maximum);
    if (maximum > 1e-5) return 3;
  }
  return 0;
}
