#include "cluster.h"
#include <cassert>

int main() {
  zhizi::Cluster c;
  assert(!c.classify());
  c.rating={385,385,385,874,874,874,874,1024};
  assert(c.classify() && c.fast==5 && c.small==3 && c.threshold==874);
  c.rating={1024,820,820,820,820,820,380,380};
  assert(c.classify() && c.fast==6 && c.small==2 && c.threshold==820);
  c.rating={0,0,380,0,890,890,890,1024};
  assert(c.classify() && c.fast==4 && c.small==1);
  c.rating={400,400,400,400,400,400,400,1024};
  assert(!c.classify());
  c.rating={1024,1024,1024,1024};
  assert(!c.classify());
  c.rating={400,400,700};
  assert(!c.classify());
  return 0;
}
