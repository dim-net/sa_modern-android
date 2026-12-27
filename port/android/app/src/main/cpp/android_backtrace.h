#pragma once

#include <dlfcn.h>
#include <stdio.h>
#include <unistd.h>
#include <unwind.h>

struct AndroidBtState {
    void **frames;
    int count;
    int max_frames;
};

static inline _Unwind_Reason_Code android_bt_callback(struct _Unwind_Context *ctx, void *arg) {
    auto *state = static_cast<AndroidBtState *>(arg);
    uintptr_t pc = _Unwind_GetIP(ctx);
    if (pc != 0) {
        if (state->count >= state->max_frames)
            return _URC_END_OF_STACK;
        state->frames[state->count++] = reinterpret_cast<void *>(pc);
    }
    return _URC_NO_REASON;
}

static inline int backtrace(void **buffer, int size) {
    AndroidBtState state{buffer, 0, size};
    _Unwind_Backtrace(android_bt_callback, &state);
    return state.count;
}

static inline void backtrace_symbols_fd(void *const *buffer, int size, int fd) {
    char line[256];
    for (int i = 0; i < size; ++i) {
        Dl_info info{};
        int n = 0;
        if (dladdr(buffer[i], &info) && info.dli_sname) {
            n = snprintf(line, sizeof(line), "#%02d %p %s (%s+0x%lx)\n",
                         i, buffer[i],
                         info.dli_fname ? info.dli_fname : "?",
                         info.dli_sname,
                         (unsigned long)((char *)buffer[i] - (char *)info.dli_saddr));
        } else {
            n = snprintf(line, sizeof(line), "#%02d %p\n", i, buffer[i]);
        }
        if (n > 0) {
            ssize_t ignored = write(fd, line, (size_t)(n < (int)sizeof(line) ? n : (int)sizeof(line) - 1));
            (void)ignored;
        }
    }
}
