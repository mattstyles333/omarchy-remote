#include <errno.h>
#include <fcntl.h>
#include <linux/input-event-codes.h>
#include <linux/uinput.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

static int emit_ev(int fd, uint16_t type, uint16_t code, int32_t value) {
    struct input_event ie;
    memset(&ie, 0, sizeof(ie));
    ie.type = type;
    ie.code = code;
    ie.value = value;
    ssize_t n = write(fd, &ie, sizeof(ie));
    return (n == (ssize_t)sizeof(ie)) ? 0 : -1;
}

static int emit_syn(int fd) {
    return emit_ev(fd, EV_SYN, SYN_REPORT, 0);
}

int or_uinput_open(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        return -1;
    }

    if (ioctl(fd, UI_SET_EVBIT, EV_KEY) < 0 ||
        ioctl(fd, UI_SET_EVBIT, EV_REL) < 0) {
        close(fd);
        return -1;
    }

    /* Pointer buttons */
    (void)ioctl(fd, UI_SET_KEYBIT, BTN_LEFT);
    (void)ioctl(fd, UI_SET_KEYBIT, BTN_RIGHT);
    (void)ioctl(fd, UI_SET_KEYBIT, BTN_MIDDLE);

    /* Relative axes */
    (void)ioctl(fd, UI_SET_RELBIT, REL_X);
    (void)ioctl(fd, UI_SET_RELBIT, REL_Y);
    (void)ioctl(fd, UI_SET_RELBIT, REL_WHEEL);
    (void)ioctl(fd, UI_SET_RELBIT, REL_HWHEEL);

    /* Standard keyboard keys (KEY_ESC .. KEY_COMPOSE) */
    for (int k = KEY_ESC; k <= KEY_COMPOSE; k++) {
        (void)ioctl(fd, UI_SET_KEYBIT, k);
    }

    struct uinput_setup usetup;
    memset(&usetup, 0, sizeof(usetup));
    usetup.id.bustype = BUS_USB;
    usetup.id.vendor = 0x1d6b;
    usetup.id.product = 0x0104;
    usetup.id.version = 1;
    snprintf(usetup.name, UINPUT_MAX_NAME_SIZE, "omarchy-remote");

    if (ioctl(fd, UI_DEV_SETUP, &usetup) < 0 ||
        ioctl(fd, UI_DEV_CREATE) < 0) {
        close(fd);
        return -1;
    }

    return fd;
}

int or_uinput_move(int fd, int dx, int dy) {
    if (fd < 0) return -1;
    if (dx != 0 && emit_ev(fd, EV_REL, REL_X, dx) < 0) return -1;
    if (dy != 0 && emit_ev(fd, EV_REL, REL_Y, dy) < 0) return -1;
    return emit_syn(fd);
}

int or_uinput_scroll(int fd, int dx, int dy) {
    if (fd < 0) return -1;
    if (dx != 0 && emit_ev(fd, EV_REL, REL_HWHEEL, dx) < 0) return -1;
    if (dy != 0 && emit_ev(fd, EV_REL, REL_WHEEL, dy) < 0) return -1;
    return emit_syn(fd);
}

int or_uinput_btn(int fd, int btn, int pressed) {
    if (fd < 0) return -1;
    if (emit_ev(fd, EV_KEY, (uint16_t)btn, pressed ? 1 : 0) < 0) return -1;
    return emit_syn(fd);
}

int or_uinput_key(int fd, int keycode, int pressed) {
    if (fd < 0) return -1;
    if (emit_ev(fd, EV_KEY, (uint16_t)keycode, pressed ? 1 : 0) < 0) return -1;
    return emit_syn(fd);
}

void or_uinput_close(int fd) {
    if (fd >= 0) {
        (void)ioctl(fd, UI_DEV_DESTROY);
        close(fd);
    }
}

int or_chmod(const char *path, unsigned int mode) {
    if (!path) return -1;
    return chmod(path, (mode_t)mode);
}

int or_random_bytes(unsigned char *buf, size_t len) {
    if (!buf && len > 0) return -1;
    int fd = open("/dev/urandom", O_RDONLY);
    if (fd < 0) return -1;
    size_t got = 0;
    while (got < len) {
        ssize_t n = read(fd, buf + got, len - got);
        if (n < 0) {
            if (errno == EINTR) continue;
            close(fd);
            return -1;
        }
        if (n == 0) {
            close(fd);
            return -1;
        }
        got += (size_t)n;
    }
    close(fd);
    return 0;
}

int or_run_cmd(const char *cmd, char *out, size_t out_cap) {
    if (!cmd) return -1;
    FILE *fp = popen(cmd, "r");
    if (!fp) return -1;
    size_t total = 0;
    if (out && out_cap > 0) {
        out[0] = '\0';
        while (total + 1 < out_cap) {
            size_t n = fread(out + total, 1, out_cap - 1 - total, fp);
            if (n == 0) break;
            total += n;
        }
        out[total] = '\0';
    } else {
        char drain[256];
        while (fread(drain, 1, sizeof(drain), fp) > 0) {}
    }
    int status = pclose(fp);
    if (status == -1) return -1;
    return WIFEXITED(status) ? WEXITSTATUS(status) : -1;
}

int or_run_cmd_stdin(const char *cmd, const char *data, size_t data_len) {
    if (!cmd) return -1;
    int pipefd[2];
    if (pipe(pipefd) < 0) return -1;

    pid_t pid = fork();
    if (pid < 0) {
        close(pipefd[0]);
        close(pipefd[1]);
        return -1;
    }
    if (pid == 0) {
        close(pipefd[1]);
        if (dup2(pipefd[0], STDIN_FILENO) < 0) _exit(127);
        close(pipefd[0]);
        int devnull = open("/dev/null", O_WRONLY);
        if (devnull >= 0) {
            (void)dup2(devnull, STDOUT_FILENO);
            (void)dup2(devnull, STDERR_FILENO);
            close(devnull);
        }
        execl("/bin/sh", "sh", "-c", cmd, (char *)NULL);
        _exit(127);
    }

    close(pipefd[0]);
    size_t written = 0;
    while (data && written < data_len) {
        ssize_t n = write(pipefd[1], data + written, data_len - written);
        if (n < 0) {
            if (errno == EINTR) continue;
            break;
        }
        written += (size_t)n;
    }
    close(pipefd[1]);

    int status = 0;
    while (waitpid(pid, &status, 0) < 0) {
        if (errno != EINTR) return -1;
    }
    return WIFEXITED(status) ? WEXITSTATUS(status) : -1;
}

void or_sleep_ms(int ms) {
    if (ms <= 0) return;
    struct timespec ts;
    ts.tv_sec = ms / 1000;
    ts.tv_nsec = (long)(ms % 1000) * 1000000L;
    (void)nanosleep(&ts, NULL);
}

long long or_now_unix(void) {
    return (long long)time(NULL);
}

int or_get_hostname(char *out, size_t out_cap) {
    if (!out || out_cap == 0) return -1;
    if (gethostname(out, out_cap) != 0) {
        out[0] = '\0';
        return -1;
    }
    out[out_cap - 1] = '\0';
    return 0;
}
