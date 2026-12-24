// SPDX-License-Identifier: Apache-2.0
// Adaptador de puerto UART POSIX/Android para espressif/esp-serial-flasher v2.2.0.
// Funciona sobre PTY (/dev/pts/N de PtyBridge) y puertos serie estándar sin libgpiod.

#define _DEFAULT_SOURCE
#define _POSIX_C_SOURCE 200809L

#include "esp_loader.h"
#include "esp_loader_io.h"

#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

typedef struct {
    esp_loader_port_t port;
    const char *device;
    uint32_t baudrate;
    int fd;
    int64_t time_end_ms;
    bool allow_modem_lines;
    esp_loader_log_level_t log_level;
} android_uart_port_t;

static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000LL + (int64_t)(ts.tv_nsec / 1000000LL);
}

static speed_t to_speed(uint32_t baud) {
    switch (baud) {
        case 9600:    return B9600;
        case 19200:   return B19200;
        case 38400:   return B38400;
        case 57600:   return B57600;
        case 115200:  return B115200;
        case 230400:  return B230400;
        case 460800:  return B460800;
        case 500000:  return B500000;
        case 576000:  return B576000;
        case 921600:  return B921600;
        case 1000000: return B1000000;
        default:      return (speed_t)-1;
    }
}

static void sleep_ms(uint32_t ms) {
    struct timespec ts;
    ts.tv_sec = (time_t)(ms / 1000u);
    ts.tv_nsec = (long)((ms % 1000u) * 1000000u);
    while (nanosleep(&ts, &ts) == -1 && errno == EINTR) {}
}

static esp_loader_error_t android_port_init(esp_loader_port_t *base) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    p->fd = open(p->device, O_RDWR | O_NOCTTY | O_NONBLOCK);
    if (p->fd < 0) {
        fprintf(stderr, "espflasher: cannot open %s: %s\n", p->device, strerror(errno));
        return ESP_LOADER_ERROR_FAIL;
    }
    struct termios tio;
    if (tcgetattr(p->fd, &tio) == 0) {
        cfmakeraw(&tio);
        tio.c_cflag |= (CLOCAL | CREAD);
        tio.c_cflag &= ~(PARENB | CSTOPB | CSIZE);
        tio.c_cflag |= CS8;
        tio.c_cc[VMIN] = 0;
        tio.c_cc[VTIME] = 0;
        speed_t sp = to_speed(p->baudrate);
        if (sp != (speed_t)-1) {
            cfsetispeed(&tio, sp);
            cfsetospeed(&tio, sp);
        }
        (void)tcsetattr(p->fd, TCSANOW, &tio);
        (void)tcflush(p->fd, TCIOFLUSH);
    }
    return ESP_LOADER_SUCCESS;
}

static void android_port_deinit(esp_loader_port_t *base) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd >= 0) {
        close(p->fd);
        p->fd = -1;
    }
}

static void set_dtr_rts(int fd, bool dtr, bool rts) {
    int status = 0;
    if (ioctl(fd, TIOCMGET, &status) != 0) return; // En PTY puede no existir: sin efecto
    if (dtr) status |= TIOCM_DTR; else status &= ~TIOCM_DTR;
    if (rts) status |= TIOCM_RTS; else status &= ~TIOCM_RTS;
    (void)ioctl(fd, TIOCMSET, &status);
}

static void android_enter_bootloader(esp_loader_port_t *base) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd < 0 || !p->allow_modem_lines) return;
    // Secuencia clásica de auto-reset NodeMCU/ESP32 (DTR=IO0, RTS=EN)
    set_dtr_rts(p->fd, false, true);
    sleep_ms(100);
    set_dtr_rts(p->fd, true, false);
    sleep_ms(50);
    set_dtr_rts(p->fd, false, false);
    (void)tcflush(p->fd, TCIFLUSH);
}

static void android_reset_target(esp_loader_port_t *base) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd < 0 || !p->allow_modem_lines) return;
    set_dtr_rts(p->fd, false, true);
    sleep_ms(100);
    set_dtr_rts(p->fd, false, false);
}

static void android_start_timer(esp_loader_port_t *base, uint32_t ms) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    p->time_end_ms = now_ms() + (int64_t)ms;
}

static uint32_t android_remaining_time(esp_loader_port_t *base) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    int64_t rem = p->time_end_ms - now_ms();
    return rem > 0 ? (uint32_t)rem : 0u;
}

static void android_delay_ms(esp_loader_port_t *base, uint32_t ms) {
    (void)base;
    sleep_ms(ms);
}

static esp_loader_error_t android_write(esp_loader_port_t *base, const uint8_t *data,
                                        uint16_t size, uint32_t timeout) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd < 0) return ESP_LOADER_ERROR_FAIL;
    int64_t deadline = now_ms() + (int64_t)timeout;
    uint16_t written = 0;
    while (written < size) {
        int64_t rem = deadline - now_ms();
        if (rem <= 0) return ESP_LOADER_ERROR_TIMEOUT;
        fd_set wfds;
        FD_ZERO(&wfds);
        FD_SET(p->fd, &wfds);
        struct timeval tv;
        tv.tv_sec = (time_t)(rem / 1000LL);
        tv.tv_usec = (suseconds_t)((rem % 1000LL) * 1000LL);
        int sel = select(p->fd + 1, NULL, &wfds, NULL, &tv);
        if (sel < 0) {
            if (errno == EINTR) continue;
            return ESP_LOADER_ERROR_FAIL;
        }
        if (sel == 0) return ESP_LOADER_ERROR_TIMEOUT;
        ssize_t n = write(p->fd, data + written, (size_t)(size - written));
        if (n < 0) {
            if (errno == EINTR || errno == EAGAIN || errno == EWOULDBLOCK) continue;
            return ESP_LOADER_ERROR_FAIL;
        }
        written = (uint16_t)(written + (uint16_t)n);
    }
    return ESP_LOADER_SUCCESS;
}

static esp_loader_error_t android_read(esp_loader_port_t *base, uint8_t *data,
                                       uint16_t size, uint32_t timeout) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd < 0) return ESP_LOADER_ERROR_FAIL;
    int64_t deadline = now_ms() + (int64_t)timeout;
    uint16_t got = 0;
    while (got < size) {
        int64_t rem = deadline - now_ms();
        if (rem <= 0) return ESP_LOADER_ERROR_TIMEOUT;
        fd_set rfds;
        FD_ZERO(&rfds);
        FD_SET(p->fd, &rfds);
        struct timeval tv;
        tv.tv_sec = (time_t)(rem / 1000LL);
        tv.tv_usec = (suseconds_t)((rem % 1000LL) * 1000LL);
        int sel = select(p->fd + 1, &rfds, NULL, NULL, &tv);
        if (sel < 0) {
            if (errno == EINTR) continue;
            return ESP_LOADER_ERROR_FAIL;
        }
        if (sel == 0) return ESP_LOADER_ERROR_TIMEOUT;
        ssize_t n = read(p->fd, data + got, (size_t)(size - got));
        if (n < 0) {
            if (errno == EINTR || errno == EAGAIN || errno == EWOULDBLOCK) continue;
            return ESP_LOADER_ERROR_FAIL;
        }
        if (n == 0) return ESP_LOADER_ERROR_TIMEOUT;
        got = (uint16_t)(got + (uint16_t)n);
    }
    return ESP_LOADER_SUCCESS;
}

static esp_loader_error_t android_change_rate(esp_loader_port_t *base, uint32_t baudrate) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (p->fd < 0) return ESP_LOADER_ERROR_FAIL;
    p->baudrate = baudrate;
    speed_t sp = to_speed(baudrate);
    if (sp == (speed_t)-1) return ESP_LOADER_ERROR_INVALID_PARAM;
    struct termios tio;
    if (tcgetattr(p->fd, &tio) == 0) {
        cfsetispeed(&tio, sp);
        cfsetospeed(&tio, sp);
        (void)tcsetattr(p->fd, TCSANOW, &tio);
    }
    return ESP_LOADER_SUCCESS;
}

static void android_log(esp_loader_port_t *base, esp_loader_log_level_t level,
                        const char *fmt, va_list args) {
    android_uart_port_t *p = container_of(base, android_uart_port_t, port);
    if (level > p->log_level) return;
    FILE *out = (level <= ESP_LOADER_LOG_LEVEL_ERROR) ? stderr : stdout;
    vfprintf(out, fmt, args);
    fputc('\n', out);
    fflush(out);
}

const esp_loader_port_ops_t android_uart_ops = {
    .init = android_port_init,
    .deinit = android_port_deinit,
    .enter_bootloader = android_enter_bootloader,
    .reset_target = android_reset_target,
    .start_timer = android_start_timer,
    .remaining_time = android_remaining_time,
    .delay_ms = android_delay_ms,
    .log = android_log,
    .log_hex = NULL,
    .write = android_write,
    .read = android_read,
    .change_transmission_rate = android_change_rate,
    .spi_set_cs = NULL,
    .sdio_write = NULL,
    .sdio_read = NULL,
    .sdio_card_init = NULL,
};
