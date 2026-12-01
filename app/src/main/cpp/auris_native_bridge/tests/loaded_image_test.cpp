// Host contract test for ../loaded_image.h.
//
// Build and run from the repo root:
//   c++ -std=c++17 -O2 -Wall -Wextra -Werror
//     app/src/main/cpp/auris_native_bridge/tests/loaded_image_test.cpp
//     -ldl -o /tmp/opencode/loaded_image_test
//   /tmp/opencode/loaded_image_test
//
// The test loads a host library in this namespace, then verifies that the
// process-wide lookup resolves the same image and symbols as dlsym. The
// Android-specific case (a library loaded by another linker namespace) is
// covered on-device by the PAWS probe/tap gates, not claimed here.

#include "../loaded_image.h"

#include <dlfcn.h>

#include <cstdio>
#include <cstring>
#include <string>

namespace {

int failures = 0;

void check(bool condition, const char *message) {
    if (!condition) {
        std::fprintf(stderr, "FAIL: %s\n", message);
        ++failures;
    }
}

} // namespace

int main() {
    void *handle = dlopen("libm.so.6", RTLD_NOW | RTLD_LOCAL);
    if (!handle) {
        std::fprintf(stderr, "SKIP: libm.so.6 not loadable: %s\n", dlerror());
        return 0;
    }

    auris::LoadedImage image;
    std::string error;
    check(auris::findLoadedImage("libm.so.6", &image, &error),
            "findLoadedImage by bare name");
    check(image.base != 0, "load bias is non-zero");
    check(image.phdr != nullptr && image.phnum > 0, "program headers captured");
    check(!image.path.empty(), "mapped path captured");
    if (!error.empty()) std::fprintf(stderr, "lookup error: %s\n", error.c_str());

    auris::LoadedImage by_path;
    error.clear();
    check(auris::findLoadedImage(image.path, &by_path, &error),
            "findLoadedImage by absolute path");
    check(by_path.base == image.base, "path and name resolve the same image");

    // signgam is a plain OBJECT; glibc's cos is STT_GNU_IFUNC and deliberately
    // not accepted, because its st_value is a resolver rather than a callable.
    uintptr_t resolved = 0;
    check(auris::lookupDynamicSymbol(image, "signgam", &resolved),
            "lookupDynamicSymbol(signgam)");
    void *expected = dlsym(handle, "signgam");
    check(expected != nullptr && resolved == reinterpret_cast<uintptr_t>(expected),
            "dynamic symbol matches dlsym");

    uintptr_t ifunc = 0;
    check(!auris::lookupDynamicSymbol(image, "cos", &ifunc),
            "IFUNC is rejected as non-callable");

    uintptr_t missing = 0;
    check(!auris::lookupDynamicSymbol(image, "__auris_missing_symbol__", &missing),
            "missing symbol fails closed");

    auris::LoadedImage absent;
    error.clear();
    check(!auris::findLoadedImage("/nonexistent/auris/libnope.so", &absent, &error),
            "absent path fails closed");
    check(!error.empty(), "absent path reports an error");

    dlclose(handle);
    if (failures != 0) {
        std::fprintf(stderr, "%d failure(s)\n", failures);
        return 1;
    }
    std::printf("loaded_image_test: OK\n");
    return 0;
}
