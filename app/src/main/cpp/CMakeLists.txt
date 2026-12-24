# Reads photos as the sensor saw them. LibRaw knows the cameras, and libjxl unpacks the newest DNG files.
cmake_minimum_required(VERSION 3.22)
project(gyeolraw C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_C_VISIBILITY_PRESET hidden)

include(FetchContent)
# Only the sources are wanted: none of these is built with its own CMake files, except highway.
function(fetch name url hash)
  FetchContent_Declare(${name} URL ${url} URL_HASH SHA256=${hash} SOURCE_SUBDIR none DOWNLOAD_NO_PROGRESS TRUE)
endfunction()
fetch(libraw https://codeload.github.com/LibRaw/LibRaw/tar.gz/refs/tags/0.22.1
  e676248284075605aa2697a66eeed7dc258820bd1d4988c724d29edffd726726)
fetch(jxl https://codeload.github.com/libjxl/libjxl/tar.gz/refs/tags/v0.11.2
  ab38928f7f6248e2a98cc184956021acb927b16a0dee71b4d260dc040a4320ea)
fetch(highway https://codeload.github.com/google/highway/tar.gz/457c891775a7397bdb0376bb1031e6e027af1c48
  5124b0501c98d9930dbb065bfa1a5bbbd59ce0f12facb7e1e33aaef01a5f1f1a)
fetch(brotli https://codeload.github.com/google/brotli/tar.gz/36533a866ed1ca4b75cf049f4521e4ec5fe24727
  9dbeae5b67739ad00f8e355a20f9af5507ed578abace0a4939a54c6c2b597005)
FetchContent_MakeAvailable(libraw jxl highway brotli)

find_package(OpenMP REQUIRED)
find_package(ZLIB REQUIRED)

# Files ending in _ph.cpp are placeholders for parts that someone leaves out.
file(GLOB_RECURSE LIBRAW_SOURCES ${libraw_SOURCE_DIR}/src/*.cpp)
list(FILTER LIBRAW_SOURCES EXCLUDE REGEX "_ph\\.cpp$|libraw_c_api\\.cpp$")
add_library(raw STATIC ${LIBRAW_SOURCES})
target_include_directories(raw PUBLIC ${libraw_SOURCE_DIR})
target_compile_definitions(raw PUBLIC LIBRAW_NODLL USE_ZLIB LIBRAW_CALLOC_RAWSTORE)
target_compile_options(raw PRIVATE -O3 -w -ffunction-sections -fdata-sections)
target_link_libraries(raw PUBLIC ZLIB::ZLIB OpenMP::OpenMP_CXX)

set(HWY_FORCE_STATIC_LIBS ON CACHE INTERNAL "")
set(HWY_ENABLE_CONTRIB OFF CACHE INTERNAL "")
set(HWY_ENABLE_EXAMPLES OFF CACHE INTERNAL "")
set(HWY_ENABLE_TESTS OFF CACHE INTERNAL "")
set(HWY_ENABLE_INSTALL OFF CACHE INTERNAL "")
add_subdirectory(${highway_SOURCE_DIR} ${highway_BINARY_DIR} EXCLUDE_FROM_ALL)

file(GLOB BROTLI_SOURCES ${brotli_SOURCE_DIR}/c/common/*.c ${brotli_SOURCE_DIR}/c/dec/*.c)
add_library(brotlidecoder STATIC ${BROTLI_SOURCES})
target_include_directories(brotlidecoder PUBLIC ${brotli_SOURCE_DIR}/c/include)

include(${jxl_SOURCE_DIR}/lib/jxl_lists.cmake)
set(JXL_SOURCES ${JPEGXL_INTERNAL_DEC_SOURCES})
list(FILTER JXL_SOURCES INCLUDE REGEX "\\.cc$")
list(TRANSFORM JXL_SOURCES PREPEND ${jxl_SOURCE_DIR}/lib/)
set(JPEGXL_MAJOR_VERSION 0)
set(JPEGXL_MINOR_VERSION 11)
set(JPEGXL_PATCH_VERSION 2)
configure_file(${jxl_SOURCE_DIR}/lib/jxl/version.h.in ${CMAKE_CURRENT_BINARY_DIR}/jxl/include/jxl/version.h @ONLY)
file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/jxl/include/jxl/jxl_export.h
  "#pragma once\n#define JXL_EXPORT\n#define JXL_NO_EXPORT\n#define JXL_DEPRECATED __attribute__((__deprecated__))\n")
add_library(jxldecoder STATIC ${JXL_SOURCES})
target_include_directories(jxldecoder
  PUBLIC ${CMAKE_CURRENT_BINARY_DIR}/jxl/include ${jxl_SOURCE_DIR}/lib/include
  PRIVATE ${jxl_SOURCE_DIR})
target_compile_definitions(jxldecoder PRIVATE JPEGXL_ENABLE_TRANSCODE_JPEG=0 JPEGXL_ENABLE_BOXES=0 JXL_INTERNAL_LIBRARY_BUILD)
target_compile_options(jxldecoder PRIVATE -O2 -w -fno-rtti -ffunction-sections -fdata-sections)
target_link_libraries(jxldecoder PRIVATE hwy brotlidecoder)

if(ANDROID)
  add_library(gyeolraw SHARED raw_jni.cpp parts_jni.cpp merge_jni.cpp merge.cpp raw_photo.cpp opcodes.cpp dng_unpack.cpp)
  target_compile_options(gyeolraw PRIVATE -O3 -Wall -Wextra)
  target_link_libraries(gyeolraw PRIVATE raw jxldecoder jnigraphics log)
  target_link_options(gyeolraw PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
else()
  # For trying it on a computer.
  add_executable(try_raw try_raw.cpp raw_photo.cpp opcodes.cpp dng_unpack.cpp)
  target_compile_options(try_raw PRIVATE -O3 -Wall -Wextra)
  target_link_libraries(try_raw PRIVATE raw jxldecoder)
  # Needs clang.
  add_executable(try_merge EXCLUDE_FROM_ALL try_merge.cpp merge.cpp)
  target_link_libraries(try_merge PRIVATE OpenMP::OpenMP_CXX)
endif()
