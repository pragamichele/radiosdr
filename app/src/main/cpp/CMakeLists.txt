cmake_minimum_required(VERSION 3.22.1)
project(radiosdr C CXX)

set(TP ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party)
set(CMAKE_C_FLAGS_RELEASE "-O3")
set(CMAKE_CXX_FLAGS_RELEASE "-O3")

# libusb 1.0.27 (LGPL-2.1)
add_library(usb1 STATIC
    ${TP}/libusb/libusb/core.c ${TP}/libusb/libusb/descriptor.c ${TP}/libusb/libusb/hotplug.c
    ${TP}/libusb/libusb/io.c ${TP}/libusb/libusb/sync.c ${TP}/libusb/libusb/strerror.c
    ${TP}/libusb/libusb/os/linux_usbfs.c ${TP}/libusb/libusb/os/events_posix.c
    ${TP}/libusb/libusb/os/threads_posix.c ${TP}/libusb/libusb/os/linux_netlink.c)
target_include_directories(usb1 PUBLIC ${TP}/libusb/libusb PRIVATE ${TP}/libusb/android ${TP}/libusb/libusb/os)
target_compile_options(usb1 PRIVATE -pthread -Wno-everything)
target_link_libraries(usb1 log)

# librtlsdr (GPL-2.0) con apertura da file descriptor
add_library(rtlsdr STATIC
    ${TP}/rtl-sdr/src/librtlsdr.c ${TP}/rtl-sdr/src/tuner_e4k.c ${TP}/rtl-sdr/src/tuner_fc0012.c
    ${TP}/rtl-sdr/src/tuner_fc0013.c ${TP}/rtl-sdr/src/tuner_fc2580.c ${TP}/rtl-sdr/src/tuner_r82xx.c)
target_include_directories(rtlsdr PUBLIC ${TP}/rtl-sdr/include)
target_compile_definitions(rtlsdr PUBLIC rtlsdr_STATIC PRIVATE DETACH_KERNEL_DRIVER=1)
target_compile_options(rtlsdr PRIVATE -Wno-everything)
target_link_libraries(rtlsdr usb1)

# KissFFT (BSD-3-Clause)
add_library(kissfft STATIC ${TP}/kissfft/kiss_fft.c)
target_include_directories(kissfft PUBLIC ${TP}/kissfft)

find_package(oboe REQUIRED CONFIG)

add_library(radiosdr SHARED jni.cpp engine.cpp audio.cpp recorder.cpp dsp/wfm.cpp dsp/rds.cpp dsp/spectrum.cpp dsp/narrow.cpp dsp/adsb.cpp dsp/afsk.cpp)
target_compile_options(radiosdr PRIVATE -O3 -ffast-math -Wall)
target_link_libraries(radiosdr rtlsdr kissfft oboe::oboe log android)
