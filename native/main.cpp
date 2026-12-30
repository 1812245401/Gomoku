#include "main.h"
#include "core/mainargs.h"
#include "vcfsolver/VCFsolver.h"
#include <iostream>

std::string Version::getKataGoVersion() { return "1.12.4-gomoku-mobile"; }
std::string Version::getGitRevision() { return "7f49ebf"; }
std::string Version::getGitRevisionWithBackend() { return getGitRevision() + "-onnx-cpu"; }
std::string Version::getKataGoVersionForHelp() { return "KataGomo " + getKataGoVersion(); }
std::string Version::getKataGoVersionFullInfo() { return getKataGoVersionForHelp() + " " + getGitRevisionWithBackend(); }

int main(int argc, const char* const* argv) {
  try {
    auto args = MainArgs::getCommandLineArgsUTF8(argc, argv);
    MainArgs::makeCoutAndCerrAcceptUTF8();
    if(args.size() > 1 && args[1] == "gtp") {
      VCFsolver::init();
      return MainCmds::gtp(std::vector<std::string>(args.begin() + 1, args.end()));
    }
    std::cout << Version::getKataGoVersionFullInfo() << std::endl;
    return 0;
  } catch(const std::exception& e) {
    std::cerr << "Engine startup failed: " << e.what() << std::endl;
    return 1;
  }
}
