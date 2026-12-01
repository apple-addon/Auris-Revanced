#pragma once

#include <dlfcn.h>
#include <elf.h>
#include <link.h>
#include <stdlib.h>

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace auris {

// One ELF object already mapped into this process.
struct LoadedImage {
    uintptr_t base = 0;
    const void *phdr = nullptr;
    size_t phnum = 0;
    std::string path;
};

namespace loaded_image_detail {

struct Match {
    uintptr_t base;
    const void *phdr;
    size_t phnum;
    std::string path;
};

inline std::string canonicalPath(const std::string &path) {
    char *resolved = realpath(path.c_str(), nullptr);
    if (!resolved) return path;
    std::string result(resolved);
    free(resolved);
    return result;
}

inline std::string baseName(const std::string &path) {
    const size_t slash = path.find_last_of('/');
    return slash == std::string::npos ? path : path.substr(slash + 1);
}

inline uintptr_t imageEnd(const LoadedImage &image) {
    if (!image.phdr || image.phnum == 0) return image.base;
    const auto *headers = static_cast<const ElfW(Phdr) *>(image.phdr);
    uintptr_t end = image.base;
    for (size_t index = 0; index < image.phnum; ++index) {
        if (headers[index].p_type != PT_LOAD) continue;
        const uintptr_t segment_end =
                image.base + headers[index].p_vaddr + headers[index].p_memsz;
        if (segment_end > end) end = segment_end;
    }
    return end;
}

// Dynamic-section pointers are either link-time offsets or already relocated
// absolute addresses depending on the loader. Accept the form that actually
// falls inside a PT_LOAD segment; reject anything else.
inline uintptr_t resolveImagePointer(const LoadedImage &image, uintptr_t value) {
    if (value == 0) return 0;
    const uintptr_t end = imageEnd(image);
    if (value >= image.base && value < end) return value;
    const uintptr_t relocated = image.base + value;
    if (relocated >= image.base && relocated < end) return relocated;
    return 0;
}

inline unsigned symbolType(unsigned char info) {
#if defined(__LP64__)
    return ELF64_ST_TYPE(info);
#else
    return ELF32_ST_TYPE(info);
#endif
}

struct Search {
    std::string target_path;
    std::string target_name;
    bool by_path;
    std::vector<Match> exact;
    std::vector<Match> named;
};

inline int visit(dl_phdr_info *info, size_t, void *data) {
    auto *search = static_cast<Search *>(data);
    if (!info || !info->dlpi_name || info->dlpi_name[0] == '\0') return 0;
    const std::string path(info->dlpi_name);
    Match match{
            static_cast<uintptr_t>(info->dlpi_addr),
            static_cast<const void *>(info->dlpi_phdr),
            static_cast<size_t>(info->dlpi_phnum),
            path,
    };
    if (search->by_path && canonicalPath(path) == search->target_path) {
        search->exact.push_back(match);
    } else if (baseName(path) == search->target_name) {
        search->named.push_back(match);
    }
    return 0;
}

inline void assign(const Match &match, LoadedImage *out) {
    out->base = match.base;
    out->phdr = match.phdr;
    out->phnum = match.phnum;
    out->path = match.path;
}

} // namespace loaded_image_detail

// Finds an ELF object that is already mapped, independent of the Android
// linker namespace that loaded it. dlopen(RTLD_NOLOAD) only sees the caller's
// namespace; the PAWS host loads its core through a separate class loader
// namespace, so the probe and tap resolve it through dl_iterate_phdr instead.
//
// `path_or_name` may be an absolute path (matched by canonical path first,
// then by basename) or a bare library name (matched by basename).
inline bool findLoadedImage(const std::string &path_or_name, LoadedImage *out,
        std::string *error) {
    if (!out) return false;
    *out = LoadedImage{};
    const bool by_path = !path_or_name.empty() && path_or_name.front() == '/';
    loaded_image_detail::Search search{
            by_path ? loaded_image_detail::canonicalPath(path_or_name) : std::string(),
            loaded_image_detail::baseName(path_or_name),
            by_path,
            {},
            {},
    };
    dl_iterate_phdr(loaded_image_detail::visit, &search);

    if (!search.exact.empty()) {
        loaded_image_detail::assign(search.exact.front(), out);
        return true;
    }
    if (search.named.empty()) {
        if (error) *error = "not loaded: " + path_or_name;
        return false;
    }
    if (search.named.size() > 1) {
        if (error) {
            std::string paths;
            for (const auto &match : search.named) {
                if (!paths.empty()) paths += ", ";
                paths += match.path;
            }
            *error = "ambiguous loaded image name " + path_or_name + ": " + paths;
        }
        return false;
    }
    loaded_image_detail::assign(search.named.front(), out);
    return true;
}

// Resolves a defined dynamic symbol by name. DT_HASH (SysV) is used because
// both packaged engines carry it; a missing or malformed table fails closed.
inline bool lookupDynamicSymbol(const LoadedImage &image, const char *name,
        uintptr_t *address) {
    if (!address || !name || name[0] == '\0') return false;
    if (!image.phdr || image.phnum == 0) return false;

    const auto *headers = static_cast<const ElfW(Phdr) *>(image.phdr);
    const ElfW(Dyn) *dynamic = nullptr;
    for (size_t index = 0; index < image.phnum; ++index) {
        if (headers[index].p_type == PT_DYNAMIC) {
            dynamic = reinterpret_cast<const ElfW(Dyn) *>(image.base + headers[index].p_vaddr);
            break;
        }
    }
    if (!dynamic) return false;

    uintptr_t symtab_value = 0;
    uintptr_t strtab_value = 0;
    uintptr_t hash_value = 0;
    uintptr_t strsz_value = 0;
    uintptr_t syment_value = 0;
    for (const ElfW(Dyn) *entry = dynamic; entry->d_tag != DT_NULL; ++entry) {
        switch (entry->d_tag) {
            case DT_SYMTAB: symtab_value = entry->d_un.d_ptr; break;
            case DT_STRTAB: strtab_value = entry->d_un.d_ptr; break;
            case DT_HASH: hash_value = entry->d_un.d_ptr; break;
            case DT_STRSZ: strsz_value = entry->d_un.d_val; break;
            case DT_SYMENT: syment_value = entry->d_un.d_val; break;
            default: break;
        }
    }
    if (symtab_value == 0 || strtab_value == 0 || hash_value == 0) return false;
    if (syment_value != 0 && syment_value != sizeof(ElfW(Sym))) return false;

    const auto *symtab = reinterpret_cast<const ElfW(Sym) *>(
            loaded_image_detail::resolveImagePointer(image, symtab_value));
    const char *strtab = reinterpret_cast<const char *>(
            loaded_image_detail::resolveImagePointer(image, strtab_value));
    const auto *hash = reinterpret_cast<const uint32_t *>(
            loaded_image_detail::resolveImagePointer(image, hash_value));
    if (!symtab || !strtab || !hash) return false;

    const uint32_t chain_count = hash[1];
    for (uint32_t index = 1; index < chain_count; ++index) {
        const ElfW(Sym) &symbol = symtab[index];
        if (symbol.st_name == 0) continue;
        if (strsz_value != 0 && symbol.st_name >= strsz_value) continue;
        if (std::strcmp(strtab + symbol.st_name, name) != 0) continue;
        if (symbol.st_shndx == SHN_UNDEF || symbol.st_value == 0) continue;
        const unsigned type = loaded_image_detail::symbolType(symbol.st_info);
        if (type != STT_FUNC && type != STT_OBJECT && type != STT_NOTYPE) continue;
        const uintptr_t resolved = symbol.st_shndx == SHN_ABS
                ? static_cast<uintptr_t>(symbol.st_value)
                : image.base + static_cast<uintptr_t>(symbol.st_value);
        if (resolved == 0) continue;
        *address = resolved;
        return true;
    }
    return false;
}

} // namespace auris
