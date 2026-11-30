// Host-side stub of <android/log.h> for paws_bridge_contract_test.cpp only.
#pragma once

#define ANDROID_LOG_INFO 4
#define ANDROID_LOG_ERROR 6

static inline int __android_log_print(int, const char *, const char *, ...) { return 0; }
