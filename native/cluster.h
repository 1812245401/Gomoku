#pragma once
// Per-inference-thread placement for asymmetric ARM CPUs. Never enlarge the
// application's allowed CPU set. Search, GTP and the UI keep their normal policy.
#include <algorithm>
#include <array>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#ifdef __ANDROID__
#include <sched.h>
#endif

namespace zhizi {
struct Cluster {
  static constexpr int Limit = 64;
  std::array<int,Limit> rating{};
  int threshold = 0;
  int fast = 0;
  int small = 0;

  // Separate the smaller cores from both the prime and performance cores.
  // A prime core on its own is not a useful parallel pool.
  bool classify() {
    auto sorted = rating;
    std::sort(sorted.begin(), sorted.end());
    auto begin = std::upper_bound(sorted.begin(), sorted.end(), 0);
    int count = int(sorted.end() - begin);
    threshold = fast = small = 0;
    if (count < 4) return false;
    double best = .18;
    for (int i = 1; i <= count - 2; ++i) {
      double gap = 1.0 - double(begin[i-1]) / begin[i];
      if (gap > best) {
        best = gap;
        threshold = begin[i];
        fast = count-i;
        small = i;
      }
    }
    return threshold > 0;
  }
#ifdef __ANDROID__
  bool read(const cpu_set_t& allowed,const char* key) {
    rating.fill(0);
    for (int i = 0; i < CPU_SETSIZE; ++i) {
      if (!CPU_ISSET(i,&allowed)) continue;
      if (i >= Limit) return false;
      char path[128];
      std::snprintf(path,sizeof(path),"/sys/devices/system/cpu/cpu%d/%s",i,key);
      std::FILE* f=std::fopen(path,"r");
      if (!f) return false;
      int ok=std::fscanf(f,"%d",&rating[i]);
      std::fclose(f);
      if (ok!=1 || rating[i]<=0) return false;
    }
    return classify();
  }
#endif
};

inline int place(int requested,int lane) {
#ifdef __ANDROID__
  const char* pool=std::getenv("B24_POOL");
  if (!pool || !*pool) return requested;
  bool split=std::strcmp(pool,"split")==0;
  if (!split && std::strcmp(pool,"fast")!=0) return requested;
  // If topology is hidden, divide the budget rather than oversubscribing.
  int fallback=split ? std::max(1,(requested+(lane==0))/2) : requested;
  cpu_set_t allowed;
  if (sched_getaffinity(0,sizeof(allowed),&allowed)!=0) return fallback;
  Cluster c;
  if (!c.read(allowed,"cpu_capacity") && !c.read(allowed,"cpufreq/cpuinfo_max_freq"))
    return fallback;
  cpu_set_t mask;
  CPU_ZERO(&mask);
  const bool useSmall=split && lane>0;
  for (int i=0;i<Cluster::Limit;++i) {
    if (c.rating[i] && (c.rating[i]<c.threshold)==useSmall) CPU_SET(i,&mask);
  }
  // Keep a single combined budget even on machines with more than eight cores.
  int total=std::min(requested,c.fast+c.small);
  int fastCount=split ? std::min(c.fast,total-1) : std::min(c.fast,total);
  int threads=useSmall ? total-fastCount : fastCount;
  if (threads<1) return fallback;
  // A hint only. Some Android schedulers restore the original affinity. The
  // asymmetric thread counts are useful even if the system ignores this mask.
  (void)sched_setaffinity(0,sizeof(mask),&mask);
  return threads;
#else
  (void)lane;
  return requested;
#endif
}
} // namespace zhizi
