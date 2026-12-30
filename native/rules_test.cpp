// Host regression for the exact source files linked into libgomoku_rules.so.
#include "rules_detail.h"
#include <algorithm>
#include <array>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <numeric>
#include <random>

namespace {
void pattern(std::initializer_list<int> black, int reason, const char* description) {
  CForbiddenPointFinder rules(15);
  for(int p: black) rules.SetStone(p%15,p/15,C_BLACK);
  uint8_t mask[225];
  describeForbidden(rules, mask);
  std::array<int8_t,225> board{};
  for(int p: black) board[p]=1;
  bool preview=forbiddenAt(board.data(),112);
  board[112]=1;
  bool replay=forbiddenAt(board.data(),112);
  if(mask[112] != reason || preview != bool(reason) || replay != preview || board[112] != 1) {
    std::fprintf(stderr,"unexpected classification: %s\n",description);
    std::exit(1);
  }
  std::printf("OK %s\n",description);
}
}

int main() {
  pattern({111,113,97,127},1,"double three");
  pattern({110,111,113,82,97,127},2,"double four");
  pattern({109,110,111,113,114},3,"overline");
  pattern({110,111,113,114},0,"exact five");
  pattern({110,111,113,114,82,97,127,142,157},0,"exact five crossing overline");
  std::mt19937 rng(20261226);
  std::array<int,225> p;
  std::iota(p.begin(),p.end(),0);
  int checked = 0;
  long long nanos=0, queryNanos=0;
  int timed=0;
  for(int n = 0; n < 512; n++) {
    std::shuffle(p.begin(),p.end(),rng);
    CForbiddenPointFinder rules(15,false);
    int count = n%150;
    std::array<int8_t,225> board{};
    for(int i = 0; i < count; i++) board[p[i]]=i%2 ? 2 : 1;
    uint8_t mask[225];
    auto start = std::chrono::steady_clock::now();
    loadPosition(rules,board.data());
    describeForbidden(rules, mask);
    nanos += std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now()-start).count();
    auto queryStart=std::chrono::steady_clock::now();
    for(int i = count; i < 225; i++) {
      int point = p[i];
      bool preview=forbiddenAt(board.data(),point);
      board[point]=1;
      bool replay=forbiddenAt(board.data(),point);
      if(bool(mask[point]) != preview || replay != preview || board[point]!=1) {
        std::fprintf(stderr,"mismatch n=%d point=%d\n",n,point);
        return 2;
      }
      board[point]=0;
      checked++;
      timed+=2;
    }
    queryNanos+=std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now()-queryStart).count();
  }
  std::printf("OK %d replay and trial queries, mean single time %.3f us\n",timed,queryNanos/(1000.*timed));
  std::printf("OK %d empty points, 512 positions, mean bulk time %.1f us\n",checked,nanos/512000.0);
}
