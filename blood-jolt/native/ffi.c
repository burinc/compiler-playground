// The ABI boundary for jolt.ffi. Blood owns all VM values and signatures.
// Native arguments are unboxed into 64-bit words before entering this file.
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#ifdef __APPLE__
#include <ffi/ffi.h>
#else
#include <ffi.h>
#endif

_Static_assert(sizeof(void *) == 8, "Blood Jolt requires a 64-bit host");
#if __BYTE_ORDER__ != __ORDER_LITTLE_ENDIAN__
#error "The low-order argument bytes must come first"
#endif

// Keep libraries resident for the process lifetime. In particular, a worker
// can use a function bound by a different domain after that domain has exited.
// Never hold the registry mutex across a loader call (initializers can reenter).
typedef struct library {
    void *handle;
    struct library *next;
    char path[];
} library;

static library *libraries;
static pthread_mutex_t libraries_lock = PTHREAD_MUTEX_INITIALIZER;

static char *terminated(const uint8_t *bytes, size_t n) {
    if (n == SIZE_MAX) return NULL;
    char *text = malloc(n + 1);
    if (text) {
        if (n) memcpy(text, bytes, n);
        text[n] = 0;
    }
    return text;
}

uint64_t jolt_ffi_open(const uint8_t *path, size_t n) {
    if (!n || n > SIZE_MAX - sizeof(library) - 1 || memchr(path, 0, n)) return 0;
    library *lib = malloc(sizeof(*lib) + n + 1);
    if (!lib) return 0;
    memcpy(lib->path, path, n);
    lib->path[n] = 0;
    lib->handle = dlopen(lib->path, RTLD_NOW | RTLD_LOCAL);
    if (!lib->handle) { free(lib); return 0; }
    lib->next = NULL;
    pthread_mutex_lock(&libraries_lock);
    library **tail = &libraries;
    while (*tail && strcmp((*tail)->path, lib->path)) tail = &(*tail)->next;
    library *existing = *tail;
    if (!existing) *tail = lib;
    pthread_mutex_unlock(&libraries_lock);
    if (existing) {
        dlclose(lib->handle);
        free(lib);
        lib = existing;
    }
    return (uintptr_t)lib->handle;
}

uint64_t jolt_ffi_lookup(const uint8_t *path, size_t path_len,
                         const uint8_t *symbol, size_t n, int32_t native_only) {
    if (!n || memchr(symbol, 0, n)) return 0;
    char *name = terminated(symbol, n);
    if (!name) return 0;
    void *address = NULL;
    pthread_mutex_lock(&libraries_lock);
    for (library *lib = libraries; lib; lib = lib->next) {
        if (path_len && (strlen(lib->path) != path_len || memcmp(path, lib->path, path_len))) continue;
        pthread_mutex_unlock(&libraries_lock);
        address = dlsym(lib->handle, name);
        pthread_mutex_lock(&libraries_lock);
        if (address || path_len) break;
    }
    pthread_mutex_unlock(&libraries_lock);
    if (!address && !native_only && !path_len) address = dlsym(RTLD_DEFAULT, name);
    free(name);
    return (uintptr_t)address;
}

void jolt_ffi_write_text(uint64_t dst, const uint8_t *text, size_t n) {
    if (n) memmove((void *)(uintptr_t)dst, text, n);
}

uint64_t jolt_ffi_string(const uint8_t *data, size_t n) {
    return (uintptr_t)terminated(data, n);
}

uint64_t jolt_ffi_allocate(uint64_t n) { return (uintptr_t)calloc(n ? n : 1, 1); }
void jolt_ffi_free(uint64_t p) { free((void *)(uintptr_t)p); }
void jolt_ffi_copy(uint64_t src, uint64_t dst, uint64_t n) {
    if (n) memmove((void *)(uintptr_t)dst, (void *)(uintptr_t)src, n);
}
uint64_t jolt_ffi_length(uint64_t p, uint64_t limit) {
    const char *s = (const char *)(uintptr_t)p;
    return limit == UINT64_MAX ? strlen(s) : strnlen(s, limit);
}

// Unaligned fields are common in packed structures. Do not dereference a
// typed pointer that may be misaligned or alias a different C type.
uint64_t jolt_ffi_read(uint64_t p, uint64_t n) {
    uint64_t value = 0;
    if (n <= sizeof(value)) memcpy(&value, (void *)(uintptr_t)p, n);
    return value;
}
void jolt_ffi_write(uint64_t p, uint64_t n, uint64_t value) {
    if (n <= sizeof(value)) memcpy((void *)(uintptr_t)p, &value, n);
}

#define ARRAY_IO(T, tag) \
    void jolt_ffi_transfer_##tag(uint64_t p, T *array, size_t len, \
                                 uint64_t start, uint64_t count, int32_t into) { \
        if (!count || start > len || count > len - start) return; \
        void *data = (void *)(uintptr_t)p; \
        if (into) memmove(array + start, data, count * sizeof(T)); \
        else memmove(data, array + start, count * sizeof(T)); \
    }
ARRAY_IO(uint8_t, u8)
ARRAY_IO(int16_t, i16)
ARRAY_IO(int32_t, i32)
ARRAY_IO(int64_t, i64)
ARRAY_IO(uint32_t, u32)
ARRAY_IO(uint64_t, u64)

// Signature byte zero is the result type. Argument type bytes follow.
// This is the only mapping from the VM's type codes to libffi objects.
static ffi_type *abi_type(uint8_t t) {
    switch (t) {
        case 'v': return &ffi_type_void;
        case 'c': return &ffi_type_sint8;
        case 'a': case 'b': case 'C': return &ffi_type_uint8;
        case 'h': return &ffi_type_sint16;
        case 'H': return &ffi_type_uint16;
        case 'i': return &ffi_type_sint32;
        case 'I': return &ffi_type_uint32;
        case 'q': return &ffi_type_sint64;
        case 'Q': return &ffi_type_uint64;
        case 'f': return &ffi_type_float;
        case 'd': return &ffi_type_double;
        case 's': case 'p': return &ffi_type_pointer;
        default: return NULL;
    }
}

static int prepare(ffi_cif *cif, ffi_type **types, const uint8_t *sig, size_t n, int32_t fixed) {
    if (!n || n - 1 > UINT32_MAX) return 0;
    ffi_type *result = abi_type(sig[0]);
    if (!result) return 0;
    for (size_t i = 1; i < n; ++i) {
        types[i - 1] = abi_type(sig[i]);
        if (!types[i - 1] || sig[i] == 'v') return 0;
    }
    if (fixed >= 0)
        return (size_t)fixed < n &&
            ffi_prep_cif_var(cif, FFI_DEFAULT_ABI, fixed, n - 1, result, types) == FFI_OK;
    return ffi_prep_cif(cif, FFI_DEFAULT_ABI, n - 1, result, types) == FFI_OK;
}

// A callback can only enter the VM that is lending the current thread to C.
// The token names a thread-local Blood box, never an address in the VM heap.
static _Thread_local uint64_t active_vm;
extern uint64_t jolt_ffi_dispatch(uint64_t token, uint64_t code, const uint64_t *args, size_t n);

int32_t jolt_ffi_invoke(uint64_t token, uint64_t address, const uint8_t *sig, size_t n,
                        int32_t fixed, const uint64_t *args, size_t argc, uint64_t *result, int32_t *native_error) {
    if (!address || !n || argc != n - 1 || argc > UINT32_MAX) return 0;
    ffi_cif cif;
    ffi_type *local_types[16];
    void *local_values[16];
    ffi_type **types = argc <= 16 ? local_types : malloc(argc * sizeof(*types));
    void **values = argc <= 16 ? local_values : malloc(argc * sizeof(*values));
    int ok = types && values && prepare(&cif, types, sig, n, fixed);
    if (ok) {
        for (size_t i = 0; i < argc; ++i) values[i] = (void *)&args[i];
        uint64_t previous = active_vm;
        active_vm = token;
        *result = 0;
        ffi_call(&cif, FFI_FN((uintptr_t)address), result, values);
        *native_error = errno;
        active_vm = previous;
    }
    if (argc > 16) { free(values); free(types); }
    return ok;
}

typedef struct {
    ffi_cif cif;
    ffi_closure *closure;
    void *code;
    ffi_type *types[];
} callback;

static void enter_vm(ffi_cif *cif, void *result, void **args, void *opaque) {
    callback *cb = opaque;
    uint64_t small[16];
    uint64_t *words = cif->nargs <= 16 ? small : malloc(cif->nargs * sizeof(*words));
    uint64_t value = 0;
    if (active_vm && words) {
        for (unsigned i = 0; i < cif->nargs; ++i) {
            words[i] = 0;
            memcpy(&words[i], args[i], cif->arg_types[i]->size);
        }
        value = jolt_ffi_dispatch(active_vm, (uintptr_t)cb->code, words, cif->nargs);
    }
    if (words != small) free(words);
    if (cif->rtype != &ffi_type_void) {
        size_t size = cif->rtype->size;
        if (size < sizeof(ffi_arg) && cif->rtype != &ffi_type_float) size = sizeof(ffi_arg);
        memcpy(result, &value, size);
    }
}

uint64_t jolt_ffi_callback(const uint8_t *sig, size_t n, uint64_t *storage) {
    if (!n || n - 1 > UINT32_MAX) return 0;
    callback *cb = calloc(1, sizeof(*cb) + (n - 1) * sizeof(ffi_type *));
    if (!cb) return 0;
    if (prepare(&cb->cif, cb->types, sig, n, -1)) {
        cb->closure = ffi_closure_alloc(sizeof(ffi_closure), &cb->code);
        if (cb->closure && ffi_prep_closure_loc(cb->closure, &cb->cif, enter_vm, cb, cb->code) == FFI_OK) {
            *storage = (uintptr_t)cb;
            return (uintptr_t)cb->code;
        }
        if (cb->closure) ffi_closure_free(cb->closure);
    }
    free(cb);
    return 0;
}

void jolt_ffi_release(uint64_t storage) {
    callback *cb = (callback *)(uintptr_t)storage;
    ffi_closure_free(cb->closure);
    free(cb);
}
