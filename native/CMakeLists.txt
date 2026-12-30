cmake_minimum_required(VERSION 3.22)
project(KataGomoMobile LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(SRC "${KATA_ROOT}/cpp")
set(ENGINE_SOURCES
 core/global.cpp core/base64.cpp core/bsearch.cpp core/commandloop.cpp core/config_parser.cpp
 core/datetime.cpp core/elo.cpp core/fancymath.cpp core/fileutils.cpp core/hash.cpp core/logger.cpp
 core/mainargs.cpp core/makedir.cpp core/md5.cpp core/multithread.cpp core/rand.cpp core/rand_helpers.cpp
 core/sha2.cpp core/threadsafecounter.cpp core/threadsafequeue.cpp core/timer.cpp
 game/board.cpp game/rules.cpp game/gamelogic.cpp game/randomopening.cpp game/boardhistory.cpp game/graphhash.cpp
 dataio/sgf.cpp dataio/loadmodel.cpp dataio/homedata.cpp dataio/files.cpp
 neuralnet/nninputs.cpp neuralnet/modelversion.cpp neuralnet/int8policy.cpp neuralnet/v105policy.cpp
 neuralnet/nneval.cpp neuralnet/desc.cpp neuralnet/onnxprotoreader.cpp
 search/timecontrols.cpp search/searchparams.cpp search/mutexpool.cpp search/search.cpp search/searchnode.cpp
 search/searchresults.cpp search/searchhelpers.cpp search/searchexplorehelpers.cpp
 search/searchmultithreadhelpers.cpp search/searchnnhelpers.cpp search/searchtimehelpers.cpp
 search/searchupdatehelpers.cpp search/asyncbot.cpp search/distributiontable.cpp search/localpattern.cpp
 search/searchnodetable.cpp search/subtreevaluebiastable.cpp search/patternbonustable.cpp
 search/analysisdata.cpp search/reportedsearchvalues.cpp
 program/gtpconfig.cpp program/setup.cpp program/playutils.cpp program/playsettings.cpp
 command/commandline.cpp command/gtp.cpp tests/testcommon.cpp
 forbiddenPoint/ForbiddenPointFinder.cpp forbiddenPoint/ForbiddenPointFinderBulk.cpp
 vcfsolver/VCFsolver.cpp vcfsolver/VCFHashTable.cpp
)
list(TRANSFORM ENGINE_SOURCES PREPEND "${SRC}/")
add_executable(katago main.cpp b24.cpp ${ENGINE_SOURCES})
target_include_directories(katago PRIVATE "${SRC}" "${SRC}/external" "${SRC}/external/tclap-1.2.2/include")
target_include_directories(katago SYSTEM PRIVATE "${SRC}/external/filesystem-1.5.8/include" "${ORT_INCLUDE}")
target_compile_definitions(katago PRIVATE USE_ONNX_CPU_BACKEND NO_LIBZIP NO_GIT_REVISION)
target_compile_options(katago PRIVATE -O2 -ffunction-sections -fdata-sections)
target_link_options(katago PRIVATE -Wl,--gc-sections)
target_link_libraries(katago PRIVATE "${ORT_LIB}")
if(ANDROID OR WIN32)
 set_source_files_properties("${SRC}/core/sha2.cpp" "${SRC}/neuralnet/desc.cpp" PROPERTIES COMPILE_DEFINITIONS "BYTE_ORDER=1234;LITTLE_ENDIAN=1234;BIG_ENDIAN=4321")
endif()
if(ANDROID)
 target_link_libraries(katago PRIVATE z)
 set_source_files_properties(b24.cpp PROPERTIES COMPILE_OPTIONS "-mtune=cortex-a76;-fno-math-errno;-ffp-contract=off")
 target_link_options(katago PRIVATE -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now)
else()
 find_package(ZLIB REQUIRED)
 target_link_libraries(katago PRIVATE ZLIB::ZLIB)
 if(WIN32)
  target_link_libraries(katago PRIVATE shell32 shlwapi ws2_32)
  set_source_files_properties(b24.cpp PROPERTIES COMPILE_DEFINITIONS "_Frees_ptr_opt_=")
  target_link_options(katago PRIVATE -Wl,--stack,8388608)
 endif()
endif()

if(ANDROID)
 add_library(gomoku_rules SHARED rules.cpp
    "${SRC}/forbiddenPoint/ForbiddenPointFinder.cpp"
    "${SRC}/forbiddenPoint/ForbiddenPointFinderBulk.cpp")
 target_include_directories(gomoku_rules PRIVATE "${SRC}" "${SRC}/external")
 target_compile_options(gomoku_rules PRIVATE -O2 -fvisibility=hidden -ffunction-sections -fdata-sections)
 target_link_options(gomoku_rules PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now)
endif()
