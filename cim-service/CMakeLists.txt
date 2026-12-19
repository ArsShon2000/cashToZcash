cmake_minimum_required(VERSION 3.24)
project(cim_service LANGUAGES CXX)

include(FetchContent)
set(USE_TLS OFF CACHE BOOL "")
set(USE_ZLIB OFF CACHE BOOL "")
set(IXWEBSOCKET_INSTALL OFF CACHE BOOL "")
FetchContent_Declare(ixwebsocket
    URL_HASH SHA256=c024334f8e45980836c67008979a884d6dcc5ef067dd2eb1fa7241f4c17ddc32
    URL https://codeload.github.com/machinezone/IXWebSocket/tar.gz/refs/tags/v11.4.6)
FetchContent_Declare(json
    URL_HASH SHA256=4b92eb0c06d10683f7447ce9406cb97cd4b453be18d7279320f7b2f025c10187
    URL https://codeload.github.com/nlohmann/json/tar.gz/refs/tags/v3.12.0)
FetchContent_MakeAvailable(ixwebsocket json)

add_library(cim-core src/xfs4iot/acceptor.cpp src/device/VirtualValidator.cpp)
target_include_directories(cim-core PUBLIC src)
target_compile_features(cim-core PUBLIC cxx_std_17)
target_link_libraries(cim-core PUBLIC nlohmann_json::nlohmann_json)

add_executable(cim-service src/xfs4iot/main.cpp)
target_link_libraries(cim-service PRIVATE cim-core ixwebsocket)

include(CTest)
if(BUILD_TESTING)
    add_executable(cim-protocol-test tests/protocol.cpp)
    target_link_libraries(cim-protocol-test PRIVATE cim-core)
    add_test(NAME cim-protocol COMMAND cim-protocol-test)
endif()
