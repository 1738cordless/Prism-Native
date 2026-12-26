# Switch 2 bundled native host and packer helper libraries for Switch Native:
#   libnxhost_s2.so    (single bundled Asterwake 1.3.4 host covering all 53 Switch 2 profiles, DM_SINGLE_HOST=1)
#   libnxlaunch_s2.so  (Switch 2 JNI shim linked against libnxhost_s2.so)
#   libdmspvopt.so     (Switch 2 on-device SPIR-V compute optimizer)
#   librewrite_scan.so (Switch 2 fast NSO rewrite scanner)
#   libooz.so          (Switch 2 Oodle/Kraken shader archive decoder)
cmake_minimum_required(VERSION 3.22)
project(nx_s2 C CXX ASM)
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384")
set(NX_SINGLE_HOST ON CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../host ${CMAKE_CURRENT_BINARY_DIR}/host)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../dm/gfx/vk_android/spvopt ${CMAKE_CURRENT_BINARY_DIR}/dmspvopt)
add_library(nxlaunch_s2 SHARED
  ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp/nxlaunch.c
  ${CMAKE_CURRENT_SOURCE_DIR}/../../dm/peanuts/peanuts_jni.c)
target_include_directories(nxlaunch_s2 PRIVATE
  ${CMAKE_CURRENT_SOURCE_DIR}/../../dm/host/android
  ${CMAKE_CURRENT_SOURCE_DIR}/../../dm/gfx/vk_android)
target_compile_options(nxlaunch_s2 PRIVATE -O2 -g -Wall -Wextra -Wno-unused-parameter)
target_link_options(nxlaunch_s2 PRIVATE -Wl,--no-undefined)
target_link_libraries(nxlaunch_s2 PRIVATE nxhost_s2 android log)
