cmake_minimum_required(VERSION 3.22.1)
project(jarvis_llm C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp is pinned to an exact release. CI clones it to ./llama.cpp once and caches it;
# otherwise CMake fetches the same tag.
set(JARVIS_LLAMA_TAG "b13568")
set(LLAMA_LOCAL "${CMAKE_CURRENT_LIST_DIR}/llama.cpp")

# Build only the libraries; no tools, servers, tests, networking or common helpers.
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP      OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE          OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE       OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS    ON  CACHE BOOL "" FORCE)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    # Every ARM CPU variant (dotprod, i8mm, SVE...) is built; the best one for the phone is
    # chosen at runtime, so older cores don't crash and newer ones run fast.
    set(GGML_BACKEND_DL       ON CACHE BOOL "" FORCE)
    set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
else()
    # x86_64 is only used by emulators and tests: one portable CPU backend.
    set(GGML_BACKEND_DL       OFF CACHE BOOL "" FORCE)
    set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
endif()

if(EXISTS "${LLAMA_LOCAL}/CMakeLists.txt")
    add_subdirectory("${LLAMA_LOCAL}" llama-build)
else()
    include(FetchContent)
    FetchContent_Declare(llama
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG        ${JARVIS_LLAMA_TAG}
        GIT_SHALLOW    TRUE)
    FetchContent_MakeAvailable(llama)
endif()

add_library(jarvis_llm SHARED jarvis_llm.cpp)
target_link_libraries(jarvis_llm PRIVATE llama ggml ggml-base android log)
target_compile_options(jarvis_llm PRIVATE -O3 -Wall)
