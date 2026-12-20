cmake_minimum_required(VERSION 3.22)
project(exestart_jni C)

add_library(exestart_jni SHARED src/exestart_jni.c)
target_link_libraries(exestart_jni log)
