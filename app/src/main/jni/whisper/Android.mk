# Whisper / ggml native module

WHISPER_LOCAL_PATH := $(call my-dir)

# C sources and C++ sources are kept in separate static libraries. ndk-build
# derives object file names from the basename alone, so ggml.c and ggml.cpp
# (and ggml-cpu.c / ggml-cpu.cpp) would collide if built in the same module.

WHISPER_COMMON_C_SRC_FILES := \
    upstream/ggml/src/ggml.c \
    upstream/ggml/src/ggml-alloc.c \
    upstream/ggml/src/ggml-quants.c \
    upstream/ggml/src/ggml-cpu/ggml-cpu.c \
    upstream/ggml/src/ggml-cpu/quants.c

WHISPER_COMMON_CPP_SRC_FILES := \
    whisper_jni.cpp \
    upstream/src/whisper.cpp \
    upstream/src/aneforge/whisper-aneforge.cpp \
    upstream/ggml/src/ggml.cpp \
    upstream/ggml/src/ggml-backend.cpp \
    upstream/ggml/src/ggml-backend-meta.cpp \
    upstream/ggml/src/ggml-backend-reg.cpp \
    upstream/ggml/src/ggml-opt.cpp \
    upstream/ggml/src/ggml-threading.cpp \
    upstream/ggml/src/gguf.cpp \
    upstream/ggml/src/ggml-cpu/ggml-cpu.cpp \
    upstream/ggml/src/ggml-cpu/repack.cpp \
    upstream/ggml/src/ggml-cpu/hbm.cpp \
    upstream/ggml/src/ggml-cpu/traits.cpp \
    upstream/ggml/src/ggml-cpu/binary-ops.cpp \
    upstream/ggml/src/ggml-cpu/unary-ops.cpp \
    upstream/ggml/src/ggml-cpu/vec.cpp \
    upstream/ggml/src/ggml-cpu/ops.cpp \
    upstream/ggml/src/ggml-cpu/tiled/tiled.cpp \
    upstream/ggml/src/ggml-cpu/tiled/tiled-kernel.cpp

ifneq ($(filter $(TARGET_ARCH_ABI),arm64-v8a armeabi-v7a),)
WHISPER_COMMON_C_SRC_FILES += \
    upstream/ggml/src/ggml-cpu/arch/arm/quants.c
WHISPER_COMMON_CPP_SRC_FILES += \
    upstream/ggml/src/ggml-cpu/arch/arm/repack.cpp
endif

ifneq ($(filter $(TARGET_ARCH_ABI),x86 x86_64),)
WHISPER_COMMON_C_SRC_FILES += \
    upstream/ggml/src/ggml-cpu/arch/x86/quants.c
WHISPER_COMMON_CPP_SRC_FILES += \
    upstream/ggml/src/ggml-cpu/arch/x86/repack.cpp \
    upstream/ggml/src/ggml-cpu/amx/amx.cpp \
    upstream/ggml/src/ggml-cpu/amx/mmq.cpp
endif

WHISPER_COMMON_C_INCLUDES := \
    $(WHISPER_LOCAL_PATH) \
    $(WHISPER_LOCAL_PATH)/upstream/include \
    $(WHISPER_LOCAL_PATH)/upstream/src \
    $(WHISPER_LOCAL_PATH)/upstream/ggml/include \
    $(WHISPER_LOCAL_PATH)/upstream/ggml/src \
    $(WHISPER_LOCAL_PATH)/upstream/ggml/src/ggml-cpu

WHISPER_COMMON_CFLAGS := \
    -O3 -fvisibility=hidden -ffunction-sections -fdata-sections \
    -ffile-prefix-map=$(abspath $(WHISPER_LOCAL_PATH))=. \
    -DGGML_USE_CPU -DWHISPER_VERSION=\"1.9.6\" -D_GNU_SOURCE \
    -Wno-unused-parameter -Wno-unused-function -Wno-sign-compare -Wno-missing-field-initializers

ifneq ($(filter $(TARGET_ARCH_ABI),arm64-v8a x86_64),)
WHISPER_COMMON_CPP_SRC_FILES += upstream/ggml/src/ggml-cpu/llamafile/sgemm.cpp
WHISPER_COMMON_CFLAGS += -DGGML_USE_LLAMAFILE
endif

WHISPER_COMMON_CONLYFLAGS := -std=gnu11 -D_GNU_SOURCE
WHISPER_COMMON_CPPFLAGS := -std=c++17 -fvisibility-inlines-hidden -fexceptions
WHISPER_COMMON_LDFLAGS := -Wl,--build-id=none -Wl,-z,max-page-size=16384 -Wl,--gc-sections -Wl,--exclude-libs,ALL
WHISPER_COMMON_LDLIBS := -llog -landroid -lm

######################################
# C sources (default flags)
include $(CLEAR_VARS)

LOCAL_PATH := $(WHISPER_LOCAL_PATH)
LOCAL_MODULE := libggml_c_static

LOCAL_SRC_FILES := $(WHISPER_COMMON_C_SRC_FILES)
LOCAL_C_INCLUDES := $(WHISPER_COMMON_C_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS)
LOCAL_CONLYFLAGS := $(WHISPER_COMMON_CONLYFLAGS)

include $(BUILD_STATIC_LIBRARY)

######################################
# Shared library (default flags)
include $(CLEAR_VARS)

LOCAL_PATH := $(WHISPER_LOCAL_PATH)
LOCAL_MODULE := libjni_whisper

LOCAL_SRC_FILES := $(WHISPER_COMMON_CPP_SRC_FILES)
LOCAL_C_INCLUDES := $(WHISPER_COMMON_C_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS)
LOCAL_CONLYFLAGS := $(WHISPER_COMMON_CONLYFLAGS)
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS)
LOCAL_LDFLAGS := $(WHISPER_COMMON_LDFLAGS)
LOCAL_LDLIBS := $(WHISPER_COMMON_LDLIBS)
LOCAL_STATIC_LIBRARIES := libggml_c_static
LOCAL_NDK_STL_VARIANT := c++_static

include $(BUILD_SHARED_LIBRARY)

######################################
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
# C sources with armv8.2-a+fp16+dotprod
include $(CLEAR_VARS)

LOCAL_PATH := $(WHISPER_LOCAL_PATH)
LOCAL_MODULE := libggml_c_v8fp16_static

LOCAL_SRC_FILES := $(WHISPER_COMMON_C_SRC_FILES)
LOCAL_C_INCLUDES := $(WHISPER_COMMON_C_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -march=armv8.2-a+fp16+dotprod
LOCAL_CONLYFLAGS := $(WHISPER_COMMON_CONLYFLAGS)

include $(BUILD_STATIC_LIBRARY)

######################################
# Shared library variant with armv8.2-a+fp16+dotprod
include $(CLEAR_VARS)

LOCAL_PATH := $(WHISPER_LOCAL_PATH)
LOCAL_MODULE := libjni_whisper_v8fp16

LOCAL_SRC_FILES := $(WHISPER_COMMON_CPP_SRC_FILES)
LOCAL_C_INCLUDES := $(WHISPER_COMMON_C_INCLUDES)
LOCAL_CFLAGS := $(WHISPER_COMMON_CFLAGS) -march=armv8.2-a+fp16+dotprod
LOCAL_CONLYFLAGS := $(WHISPER_COMMON_CONLYFLAGS)
LOCAL_CPPFLAGS := $(WHISPER_COMMON_CPPFLAGS)
LOCAL_LDFLAGS := $(WHISPER_COMMON_LDFLAGS)
LOCAL_LDLIBS := $(WHISPER_COMMON_LDLIBS)
LOCAL_STATIC_LIBRARIES := libggml_c_v8fp16_static
LOCAL_NDK_STL_VARIANT := c++_static

include $(BUILD_SHARED_LIBRARY)
endif
