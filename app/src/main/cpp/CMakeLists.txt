cmake_minimum_required(VERSION 3.22.1)
project(qwenbridge LANGUAGES CXX)

add_library(qwenbridge SHARED qwen_bridge.cpp)
find_library(log-lib log REQUIRED)

target_compile_features(qwenbridge PRIVATE cxx_std_17)
target_link_libraries(qwenbridge PRIVATE ${log-lib} dl android)
